package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.TaskWithNote
import com.example.ui.theme.FrauncesFontFamily
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.viewmodel.NoteTaskGroup
import com.example.viewmodel.TaskFilter
import com.example.viewmodel.TasksUiState

@Composable
fun TasksScreen(
    uiState: TasksUiState,
    onSelectFilter: (TaskFilter) -> Unit,
    onSelectCollection: (String?) -> Unit,
    onToggleTask: (noteId: String, lineIndex: Int) -> Unit,
    onOpenNote: (noteId: String, lineIndex: Int?) -> Unit,
    onCreateNote: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val overallProgress by animateFloatAsState(
        targetValue = if (uiState.totalCount <= 0) 0f else uiState.doneCount.toFloat() / uiState.totalCount.toFloat(),
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "overall_task_progress",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Tasks",
                        style = MaterialTheme.typography.headlineLarge.copy(fontFamily = FrauncesFontFamily),
                        color = colorScheme.onBackground,
                    )
                    Text(
                        text = when {
                            uiState.totalCount == 0 -> "Checklists across your notes appear here"
                            uiState.openCount == 0 -> "All ${uiState.doneCount} tasks complete"
                            else -> "${uiState.openCount} open · ${uiState.notesWithTasksCount} ${if (uiState.notesWithTasksCount == 1) "note" else "notes"}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.testTag("tasks_settings_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = "Settings",
                        tint = colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Summary progress banner when any tasks exist
            if (uiState.totalCount > 0) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.65f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = if (uiState.openCount == 0) colorScheme.primary else colorScheme.primaryContainer,
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = if (uiState.openCount == 0) Icons.Rounded.CheckCircle else Icons.Rounded.TaskAlt,
                                            contentDescription = null,
                                            tint = if (uiState.openCount == 0) colorScheme.onPrimary else colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                                Column {
                                    Text(
                                        text = if (uiState.openCount == 0) "Everything checked off" else "${uiState.doneCount} of ${uiState.totalCount} done",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = colorScheme.onSurface,
                                    )
                                    Text(
                                        text = "Tap any box to update its note immediately",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (uiState.openCount == 0) colorScheme.primaryContainer else colorScheme.surfaceContainerHighest,
                            ) {
                                Text(
                                    text = "${(overallProgress * 100).toInt()}%",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (uiState.openCount == 0) colorScheme.onPrimaryContainer else colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                        }
                        LinearProgressIndicator(
                            progress = { overallProgress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(999.dp)),
                            color = colorScheme.primary,
                            trackColor = colorScheme.surfaceContainerHighest,
                            strokeCap = StrokeCap.Round,
                        )
                    }
                }
            }

            // Filter row: Open / All / Done + collection chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TaskFilter.entries.forEach { filter ->
                    val selected = uiState.filter == filter
                    val count = when (filter) {
                        TaskFilter.OPEN -> uiState.openCount
                        TaskFilter.ALL -> uiState.totalCount
                        TaskFilter.COMPLETED -> uiState.doneCount
                    }
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectFilter(filter) },
                        label = {
                            Text(
                                text = if (uiState.totalCount > 0) "${filter.label} ($count)" else filter.label,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = colorScheme.primaryContainer,
                            selectedLabelColor = colorScheme.onPrimaryContainer,
                        ),
                        modifier = Modifier.testTag("tasks_filter_${filter.name.lowercase()}"),
                    )
                }

                if (uiState.availableCollections.size > 1) {
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(22.dp)
                            .background(colorScheme.outlineVariant),
                    )
                    uiState.availableCollections.forEach { collection ->
                        val selected = uiState.selectedCollection == collection
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectCollection(collection) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.Folder,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            label = {
                                Text(
                                    text = collection,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            },
                            modifier = Modifier.testTag("tasks_col_$collection"),
                        )
                    }
                }
            }

            if (uiState.groups.isEmpty()) {
                TasksEmptyState(
                    hasAnyTasks = uiState.totalCount > 0,
                    filter = uiState.filter,
                    onShowAll = { onSelectFilter(TaskFilter.ALL) },
                    onCreateNote = onCreateNote,
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("tasks_list"),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 104.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(uiState.groups, key = { it.noteId }) { group ->
                        NoteTaskGroupCard(
                            group = group,
                            onOpenNote = { onOpenNote(group.noteId, null) },
                            onOpenTask = { lineIndex -> onOpenNote(group.noteId, lineIndex) },
                            onToggleTask = { lineIndex -> onToggleTask(group.noteId, lineIndex) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NoteTaskGroupCard(
    group: NoteTaskGroup,
    onOpenNote: () -> Unit,
    onOpenTask: (Int) -> Unit,
    onToggleTask: (Int) -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val isComplete = group.totalCountInNote > 0 && group.doneCountInNote == group.totalCountInNote
    val animatedProgress by animateFloatAsState(
        targetValue = group.progress,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "group_progress_${group.noteId}",
    )

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colorScheme.surfaceContainerLowest,
        border = BorderStroke(
            width = 1.dp,
            color = if (isComplete) colorScheme.primary.copy(alpha = 0.45f) else colorScheme.outlineVariant.copy(alpha = 0.65f),
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("task_group_${group.noteId}"),
    ) {
        Column {
            // Note header row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenNote)
                    .padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Description,
                    contentDescription = null,
                    tint = if (isComplete) colorScheme.primary else colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = group.noteTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = group.collection,
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (isComplete) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                ) {
                    Text(
                        text = "${group.doneCountInNote}/${group.totalCountInNote}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        fontWeight = FontWeight.SemiBold,
                        color = if (isComplete) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = "Open note",
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }

            // Hairline progress bar
            LinearProgressIndicator(
                progress = { animatedProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(999.dp)),
                color = if (isComplete) colorScheme.primary else colorScheme.secondary,
                trackColor = colorScheme.surfaceContainerHighest,
                strokeCap = StrokeCap.Round,
            )

            Spacer(Modifier.height(6.dp))

            // Task rows
            group.tasks.forEachIndexed { idx, task ->
                if (idx > 0) {
                    HorizontalDivider(
                        color = colorScheme.outlineVariant.copy(alpha = 0.35f),
                        modifier = Modifier.padding(start = 52.dp, end = 16.dp),
                    )
                }
                TaskItemRow(
                    task = task,
                    onToggle = { onToggleTask(task.lineIndex) },
                    onOpen = { onOpenTask(task.lineIndex) },
                )
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun TaskItemRow(
    task: TaskWithNote,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val textColor by animateColorAsState(
        targetValue = if (task.isDone) colorScheme.onSurfaceVariant.copy(alpha = 0.72f) else colorScheme.onSurface,
        animationSpec = tween(160),
        label = "task_text_color",
    )
    val startIndent = (task.indentLevel.coerceIn(0, 3) * 14).dp

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(start = 4.dp + startIndent, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = onToggle,
            modifier = Modifier.testTag("task_toggle_${task.noteId}_${task.lineIndex}"),
        ) {
            Icon(
                imageVector = if (task.isDone) Icons.Outlined.CheckBox else Icons.Outlined.CheckBoxOutlineBlank,
                contentDescription = if (task.isDone) "Mark task incomplete" else "Mark task complete",
                tint = if (task.isDone) colorScheme.primary else colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
        }
        Text(
            text = task.text,
            style = MaterialTheme.typography.bodyMedium.copy(
                textDecoration = if (task.isDone) TextDecoration.LineThrough else TextDecoration.None,
            ),
            color = textColor,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 10.dp),
        )
    }
}

@Composable
private fun TasksEmptyState(
    hasAnyTasks: Boolean,
    filter: TaskFilter,
    onShowAll: () -> Unit,
    onCreateNote: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Surface(
            shape = CircleShape,
            color = colorScheme.primaryContainer.copy(alpha = 0.65f),
            modifier = Modifier.size(64.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (hasAnyTasks && filter == TaskFilter.OPEN) Icons.Rounded.CheckCircle else Icons.Outlined.Checklist,
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(30.dp),
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = when {
                hasAnyTasks && filter == TaskFilter.OPEN -> "All caught up!"
                hasAnyTasks && filter == TaskFilter.COMPLETED -> "No completed tasks yet"
                else -> "No checklists yet"
            },
            style = MaterialTheme.typography.headlineSmall.copy(fontFamily = FrauncesFontFamily),
            color = colorScheme.onSurface,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = when {
                hasAnyTasks && filter == TaskFilter.OPEN -> "Every checkbox across your filtered notes is checked off."
                hasAnyTasks && filter == TaskFilter.COMPLETED -> "Check off an item in any note or switch to Open tasks."
                else -> "Add lines like \"- [ ] Inspect rotor hub\" to any note and track them all here."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
        Spacer(Modifier.height(18.dp))
        if (hasAnyTasks) {
            Button(onClick = onShowAll) {
                Text("Show all tasks")
            }
        } else {
            Button(onClick = onCreateNote) {
                Text("Create note")
            }
        }
    }
}
