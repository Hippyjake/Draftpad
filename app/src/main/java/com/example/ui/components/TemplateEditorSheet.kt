package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FlightTakeoff
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.NoteTemplate
import com.example.data.StarterWikiContent
import com.example.data.TemplateEngine
import com.example.markdown.MarkdownParser
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.viewmodel.TemplateEditorDraft
import com.example.viewmodel.TemplateFocusedField

fun templateIconFor(template: NoteTemplate): ImageVector = when {
    !template.isBuiltIn -> Icons.Outlined.AutoAwesome
    template.id == "blank" -> Icons.Outlined.NoteAdd
    template.id == "wiki_concept" -> Icons.Outlined.MenuBook
    template.id == "meeting" -> Icons.Outlined.Groups
    template.id == "work_trip_planner" -> Icons.Outlined.FlightTakeoff
    template.id == "tech_spec" -> Icons.Outlined.Code
    else -> Icons.Outlined.Description
}

@Composable
fun TemplatePlaceholderBadges(
    template: NoteTemplate,
    modifier: Modifier = Modifier,
) {
    val tokens = remember(template.defaultTitle, template.content) {
        TemplateEngine.detectPlaceholders(template.defaultTitle, template.content)
    }
    if (tokens.isEmpty()) return
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tokens.take(2).forEach { token ->
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
            ) {
                Text(
                    text = token,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                    ),
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
        if (tokens.size > 2) {
            Text(
                text = "+${tokens.size - 2}",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp,
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun TemplateEditorDialog(
    draft: TemplateEditorDraft,
    availableCollections: List<String>,
    knownTitlesLower: Set<String>,
    showCodeLineNumbers: Boolean,
    onNameChange: (String) -> Unit,
    onDescriptionChange: (String) -> Unit,
    onDefaultTitleChange: (TextFieldValue) -> Unit,
    onCollectionChange: (String) -> Unit,
    onBodyChange: (TextFieldValue) -> Unit,
    onFocusField: (TemplateFocusedField) -> Unit,
    onTogglePreview: (Boolean) -> Unit,
    onInsertPlaceholder: (String) -> Unit,
    onSave: () -> Unit,
    onRequestClose: () -> Unit,
    onCancelDiscard: () -> Unit,
    onConfirmDiscard: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val collections = remember(availableCollections, draft.collection) {
        linkedSetOf<String>().apply {
            addAll(StarterWikiContent.defaultCollections)
            addAll(availableCollections)
            if (draft.collection.isNotBlank()) add(draft.collection)
        }.toList()
    }

    Dialog(
        onDismissRequest = onRequestClose,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = false,
        ),
    ) {
        BackHandler(onBack = onRequestClose)

        Surface(
            modifier = Modifier
                .fillMaxSize()
                .background(colorScheme.background)
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
            color = colorScheme.background,
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Top Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 760.dp)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onRequestClose,
                        modifier = Modifier.testTag("template_editor_close_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Close template editor",
                        )
                    }
                    Text(
                        text = if (draft.isEditingExisting) "Edit Template" else "New Template",
                        style = MaterialTheme.typography.headlineMedium,
                        color = colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Button(
                        onClick = onSave,
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .testTag("template_editor_save_button"),
                    ) {
                        Text("Save")
                    }
                }

                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.6f))

                // Mode Switcher (Write / Preview)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 760.dp)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = !draft.isPreview,
                            onClick = { onTogglePreview(false) },
                            shape = SegmentedButtonDefaults.itemShape(0, 2),
                            icon = {
                                Icon(
                                    imageVector = Icons.Outlined.Edit,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            modifier = Modifier.testTag("template_editor_mode_write"),
                        ) {
                            Text("Write")
                        }
                        SegmentedButton(
                            selected = draft.isPreview,
                            onClick = { onTogglePreview(true) },
                            shape = SegmentedButtonDefaults.itemShape(1, 2),
                            icon = {
                                Icon(
                                    imageVector = Icons.Outlined.Visibility,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            modifier = Modifier.testTag("template_editor_mode_preview"),
                        ) {
                            Text("Preview")
                        }
                    }
                }

                // Body Content
                AnimatedContent(
                    targetState = draft.isPreview,
                    transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .widthIn(max = 760.dp),
                    label = "template_editor_preview_toggle",
                ) { previewing ->
                    if (previewing) {
                        val renderedTitle = remember(draft.defaultTitleField.text, draft.collection, draft.name) {
                            val rawTitle = draft.defaultTitleField.text.ifBlank { draft.name.ifBlank { "Untitled Note" } }
                            TemplateEngine.renderText(rawTitle, title = "", collection = draft.collection)
                                .ifBlank { "Untitled Note" }
                        }
                        val renderedBody = remember(draft.bodyField.text, renderedTitle, draft.collection) {
                            TemplateEngine.renderText(
                                template = draft.bodyField.text,
                                title = renderedTitle,
                                collection = draft.collection,
                            )
                        }
                        val parsed = remember(renderedBody) { MarkdownParser.parse(renderedBody) }

                        Column(modifier = Modifier.fillMaxSize()) {
                            Surface(
                                color = colorScheme.primaryContainer.copy(alpha = 0.45f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 4.dp),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                                    Text(
                                        text = "SAMPLE NOTE TITLE · ${draft.collection}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                                    )
                                    Text(
                                        text = renderedTitle,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = colorScheme.onPrimaryContainer,
                                    )
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            MarkdownPreview(
                                parsed = parsed,
                                knownTitlesLower = knownTitlesLower,
                                backlinks = emptyList(),
                                outgoingLinks = emptyList(),
                                unlinkedMentions = emptyList(),
                                showCodeLineNumbers = showCodeLineNumbers,
                                onToggleTask = {},
                                onWikiLinkClick = {},
                                onTagClick = {},
                                onBacklinkClick = {},
                                onConvertMention = {},
                                onCopiedCode = {},
                                modifier = Modifier.weight(1f),
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp)
                                .padding(bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            OutlinedTextField(
                                value = draft.name,
                                onValueChange = onNameChange,
                                label = { Text("Template name") },
                                placeholder = { Text("e.g., Weekly Status Update") },
                                isError = draft.nameError != null,
                                supportingText = draft.nameError?.let { err -> { Text(err) } },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("template_editor_name_input"),
                            )

                            OutlinedTextField(
                                value = draft.description,
                                onValueChange = onDescriptionChange,
                                label = { Text("Short description (optional)") },
                                placeholder = { Text("Shown in the new note picker") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("template_editor_description_input"),
                            )

                            OutlinedTextField(
                                value = draft.defaultTitleField,
                                onValueChange = onDefaultTitleChange,
                                label = { Text("Default note title") },
                                placeholder = { Text("e.g., Sync - {{date}}") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .onFocusChanged { if (it.isFocused) onFocusField(TemplateFocusedField.DEFAULT_TITLE) }
                                    .testTag("template_editor_default_title_input"),
                            )

                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "Default collection",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colorScheme.onSurfaceVariant,
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    collections.forEach { col ->
                                        FilterChip(
                                            selected = draft.collection == col,
                                            onClick = { onCollectionChange(col) },
                                            label = { Text(col) },
                                        )
                                    }
                                }
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = if (draft.focusedField == TemplateFocusedField.DEFAULT_TITLE) {
                                        "Insert variable into title"
                                    } else {
                                        "Insert variable into body"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colorScheme.onSurfaceVariant,
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    TemplateEngine.supportedPlaceholders.forEach { ph ->
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = colorScheme.surfaceContainerHigh,
                                            border = BorderStroke(1.dp, colorScheme.outlineVariant),
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable { onInsertPlaceholder(ph.token) }
                                                .testTag("template_var_${ph.label.lowercase()}"),
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                            ) {
                                                Text(
                                                    text = ph.token,
                                                    style = MaterialTheme.typography.labelMedium.copy(
                                                        fontFamily = JetBrainsMonoFontFamily,
                                                    ),
                                                    color = colorScheme.primary,
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            OutlinedTextField(
                                value = draft.bodyField,
                                onValueChange = onBodyChange,
                                label = { Text("Markdown template body") },
                                textStyle = TextStyle(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 14.sp,
                                    lineHeight = 22.sp,
                                    color = colorScheme.onSurface,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 240.dp)
                                    .onFocusChanged { if (it.isFocused) onFocusField(TemplateFocusedField.BODY) }
                                    .testTag("template_editor_body_input"),
                            )
                        }
                    }
                }
            }
        }

        if (draft.showDiscardConfirm) {
            AlertDialog(
                onDismissRequest = onCancelDiscard,
                title = { Text("Discard changes?") },
                text = { Text("You have unsaved edits to this template.") },
                confirmButton = {
                    Button(onClick = onConfirmDiscard) {
                        Text("Discard")
                    }
                },
                dismissButton = {
                    TextButton(onClick = onCancelDiscard) {
                        Text("Keep editing")
                    }
                },
            )
        }
    }
}
