package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FlightTakeoff
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.NoteTemplate
import com.example.ui.components.TemplatePlaceholderBadges
import com.example.ui.components.templateIconFor
import com.example.viewmodel.TemplatesUiState

@Composable
fun TemplatesScreen(
    state: TemplatesUiState,
    onBack: () -> Unit,
    onSearchChange: (String) -> Unit,
    onCreateNew: () -> Unit,
    onUseTemplate: (NoteTemplate) -> Unit,
    onEditTemplate: (NoteTemplate) -> Unit,
    onDuplicateTemplate: (NoteTemplate) -> Unit,
    onDuplicateAndEdit: (NoteTemplate) -> Unit,
    onDeleteTemplate: (String) -> Unit,
    onOpenBackup: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)

    val colorScheme = MaterialTheme.colorScheme
    var templateToDelete by remember { mutableStateOf<NoteTemplate?>(null) }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
        containerColor = colorScheme.background,
        floatingActionButton = {
            FloatingActionButton(
                onClick = onCreateNew,
                containerColor = colorScheme.primary,
                contentColor = colorScheme.onPrimary,
                modifier = Modifier.testTag("templates_new_fab"),
            ) {
                Icon(Icons.Outlined.Add, contentDescription = "New template")
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 720.dp)
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("templates_back_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Templates",
                        style = MaterialTheme.typography.headlineMedium,
                        color = colorScheme.onSurface,
                    )
                    Text(
                        text = "${state.customTemplates.size} custom · ${state.builtInTemplates.size} built-in",
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = onOpenBackup,
                    modifier = Modifier.testTag("templates_backup_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Archive,
                        contentDescription = "Backup templates",
                        tint = colorScheme.onSurfaceVariant,
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 6.dp,
                    bottom = 96.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Search / Filter bar
                item(key = "templates_search") {
                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = onSearchChange,
                        placeholder = { Text("Filter templates by name or collection…") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Search,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                        },
                        trailingIcon = if (state.searchQuery.isNotEmpty()) {
                            {
                                IconButton(onClick = { onSearchChange("") }) {
                                    Icon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = "Clear filter",
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        } else null,
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 4.dp)
                            .testTag("templates_search_input"),
                    )
                }

                // My Templates Section
                item(key = "section_custom") {
                    Text(
                        text = "My Templates (${state.filteredCustom.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = colorScheme.primary,
                        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
                    )
                }

                if (state.customTemplates.isEmpty() && state.searchQuery.isBlank()) {
                    item(key = "empty_custom") {
                        val workTrip = remember(state.builtInTemplates) {
                            state.builtInTemplates.firstOrNull { it.id == "work_trip_planner" }
                        }
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.6f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = colorScheme.primaryContainer,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.AutoAwesome,
                                            contentDescription = null,
                                            tint = colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(10.dp).size(22.dp),
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Build your own reusable blueprints",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = colorScheme.onSurface,
                                        )
                                        Text(
                                            text = "Use placeholders like {{date}} and {{weekday}}, or save any open note as a template.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = onCreateNew,
                                        modifier = Modifier.testTag("templates_empty_create_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Add,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text("Create")
                                    }
                                    if (workTrip != null) {
                                        OutlinedButton(
                                            onClick = { onDuplicateAndEdit(workTrip) },
                                            modifier = Modifier.testTag("templates_empty_clone_trip_button"),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.FlightTakeoff,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text("Clone Work Trip")
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else if (state.filteredCustom.isEmpty()) {
                    item(key = "empty_custom_filtered") {
                        Text(
                            text = "No custom templates match \"${state.searchQuery}\".",
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 4.dp),
                        )
                    }
                } else {
                    items(state.filteredCustom, key = { "custom_${it.id}" }) { tpl ->
                        TemplateManagerCard(
                            template = tpl,
                            isBuiltIn = false,
                            onUse = { onUseTemplate(tpl) },
                            onEdit = { onEditTemplate(tpl) },
                            onDuplicate = { onDuplicateTemplate(tpl) },
                            onDelete = { templateToDelete = tpl },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }

                // Built-In Starters Section
                item(key = "section_builtin") {
                    Text(
                        text = "Built-In Starters (${state.filteredBuiltIn.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 12.dp, bottom = 2.dp),
                    )
                }

                if (state.filteredBuiltIn.isEmpty()) {
                    item(key = "empty_builtin_filtered") {
                        Text(
                            text = "No built-in starters match \"${state.searchQuery}\".",
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 4.dp),
                        )
                    }
                } else {
                    items(state.filteredBuiltIn, key = { "builtin_${it.id}" }) { tpl ->
                        TemplateManagerCard(
                            template = tpl,
                            isBuiltIn = true,
                            onUse = { onUseTemplate(tpl) },
                            onEdit = { onDuplicateAndEdit(tpl) },
                            onDuplicate = { onDuplicateTemplate(tpl) },
                            onDelete = null,
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
        }
    }

    templateToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { templateToDelete = null },
            title = { Text("Delete template?") },
            text = {
                Text("Remove \"${target.name}\" from My Templates? Existing notes created from it are untouched.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteTemplate(target.id)
                        templateToDelete = null
                    },
                    modifier = Modifier.testTag("confirm_delete_template_button"),
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { templateToDelete = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun TemplateManagerCard(
    template: NoteTemplate,
    isBuiltIn: Boolean,
    onUse: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (isBuiltIn) colorScheme.outlineVariant.copy(alpha = 0.55f)
            else colorScheme.primary.copy(alpha = 0.25f),
        ),
        tonalElevation = if (isBuiltIn) 0.dp else 1.dp,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onUse)
            .testTag("template_mgr_card_${template.id}"),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isBuiltIn) colorScheme.surfaceContainerHigh
                    else colorScheme.primaryContainer.copy(alpha = 0.75f),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(40.dp),
                    ) {
                        Icon(
                            imageVector = templateIconFor(template),
                            contentDescription = null,
                            tint = if (isBuiltIn) colorScheme.primary
                            else colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = template.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = colorScheme.surfaceContainerHigh,
                        ) {
                            Text(
                                text = template.collection,
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                        }
                    }
                    if (template.description.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = template.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.height(5.dp))
                    TemplatePlaceholderBadges(template = template)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(
                    onClick = onUse,
                    modifier = Modifier.testTag("template_use_${template.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.NoteAdd,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Use")
                }
                TextButton(
                    onClick = onEdit,
                    modifier = Modifier.testTag("template_edit_${template.id}"),
                ) {
                    Icon(
                        imageVector = if (isBuiltIn) Icons.Outlined.ContentCopy else Icons.Outlined.Edit,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(if (isBuiltIn) "Duplicate & Edit" else "Edit")
                }
                if (!isBuiltIn) {
                    IconButton(
                        onClick = onDuplicate,
                        modifier = Modifier.testTag("template_dup_${template.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ContentCopy,
                            contentDescription = "Duplicate template",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                if (onDelete != null) {
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.testTag("template_delete_${template.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "Delete template",
                            tint = colorScheme.error,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}
