package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.NoteWithStats
import com.example.search.FullTextSearchResult
import com.example.ui.screens.buildHighlightedText
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalSyntaxColors
import kotlin.math.abs

enum class PaletteMode {
    NOTES,
    COMMANDS,
}

data class PaletteCommand(
    val id: String,
    val group: String,
    val label: String,
    val icon: ImageVector,
    val shortcut: String? = null,
    val keywords: String = "",
    val onExecute: () -> Unit,
)

@Composable
fun QuickSwitcherOverlay(
    visible: Boolean,
    notes: List<NoteWithStats>,
    fullTextResults: List<FullTextSearchResult>,
    recentNoteIds: List<String>,
    commands: List<PaletteCommand>,
    initialMode: PaletteMode = PaletteMode.NOTES,
    onSearchQueryChange: (String) -> Unit,
    onOpenNote: (String) -> Unit,
    onOpenNoteWithMatch: (noteId: String, matchQuery: String, lineIndex: Int) -> Unit,
    onCreateNoteByTitle: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val syntax = LocalSyntaxColors.current
    var query by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf(initialMode) }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(visible, initialMode) {
        if (visible) {
            query = ""
            mode = initialMode
            onSearchQueryChange("")
            try {
                focusRequester.requestFocus()
            } catch (_: Exception) {
                // Focus optional on environments without attached IME
            }
        }
    }

    LaunchedEffect(query, visible) {
        if (visible) {
            onSearchQueryChange(query)
        }
    }

    val effectiveMode = if (query.startsWith(">")) PaletteMode.COMMANDS else mode
    val effectiveQuery = (if (query.startsWith(">")) query.removePrefix(">") else query).trim()
    val qLower = effectiveQuery.lowercase()

    val recentRank = remember(recentNoteIds) {
        recentNoteIds.withIndex().associate { it.value to it.index }
    }

    val fullTextById = remember(fullTextResults, qLower) {
        if (qLower.isEmpty()) emptyMap() else fullTextResults.associateBy { it.note.note.id }
    }

    val filteredNotes = remember(notes, fullTextResults, qLower, recentRank) {
        if (qLower.isNotEmpty() && fullTextResults.isNotEmpty()) {
            fullTextResults.map { it.note }
        } else {
            notes.filter { item ->
                qLower.isEmpty() ||
                    item.note.titleLower.contains(qLower) ||
                    item.note.collection.lowercase().contains(qLower) ||
                    item.note.snippet.lowercase().contains(qLower) ||
                    item.tags.any { it.contains(qLower) }
            }.sortedWith(
                compareBy<NoteWithStats>(
                    { if (qLower.isNotEmpty() && it.note.titleLower.startsWith(qLower)) 0 else 1 },
                    { recentRank[it.note.id] ?: Int.MAX_VALUE },
                    { if (it.note.isPinned) 0 else 1 },
                    { -it.note.updatedAt },
                ),
            )
        }
    }

    val exactTitleMatch = remember(notes, qLower) {
        qLower.isNotEmpty() && notes.any { it.note.titleLower == qLower }
    }

    val filteredCommands = remember(commands, qLower) {
        commands.filter { cmd ->
            qLower.isEmpty() ||
                cmd.label.lowercase().contains(qLower) ||
                cmd.group.lowercase().contains(qLower) ||
                cmd.keywords.lowercase().contains(qLower)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Scrim fade
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(150)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colorScheme.scrim.copy(alpha = 0.42f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss,
                    )
                    .testTag("palette_scrim"),
            )
        }

        // Spring-animated Palette Card
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(160)) +
                slideInVertically(
                    animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow),
                    initialOffsetY = { -it / 6 },
                ) +
                scaleIn(
                    initialScale = 0.94f,
                    animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow),
                ),
            exit = fadeOut(tween(140)) +
                slideOutVertically(tween(140), targetOffsetY = { -it / 8 }) +
                scaleOut(tween(140), targetScale = 0.96f),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 20.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = colorScheme.surface,
                tonalElevation = 6.dp,
                shadowElevation = 12.dp,
                border = BorderStroke(1.dp, colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 580.dp)
                    .heightIn(max = 520.dp)
                    .testTag("quick_switcher_card"),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Search bar row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (effectiveMode == PaletteMode.COMMANDS) Icons.Outlined.Terminal else Icons.Outlined.Search,
                            contentDescription = null,
                            tint = colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = colorScheme.onSurface,
                                fontFamily = if (effectiveMode == PaletteMode.COMMANDS) JetBrainsMonoFontFamily else MaterialTheme.typography.bodyLarge.fontFamily,
                            ),
                            cursorBrush = SolidColor(colorScheme.primary),
                            modifier = Modifier
                                .weight(1f)
                                .padding(vertical = 8.dp)
                                .focusRequester(focusRequester)
                                .testTag("palette_search_input"),
                            decorationBox = { inner ->
                                Box {
                                    if (query.isEmpty()) {
                                        Text(
                                            text = if (effectiveMode == PaletteMode.COMMANDS) {
                                                "Run a command…"
                                            } else {
                                                "Jump to note or type > for commands…"
                                            },
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    inner()
                                }
                            },
                        )
                        IconButton(onClick = onDismiss, modifier = Modifier.testTag("palette_close_button")) {
                            Icon(Icons.Outlined.Close, contentDescription = "Close palette", modifier = Modifier.size(20.dp))
                        }
                    }

                    // Mode switcher pills
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilterChip(
                            selected = effectiveMode == PaletteMode.NOTES,
                            onClick = {
                                mode = PaletteMode.NOTES
                                if (query.startsWith(">")) query = query.removePrefix(">")
                            },
                            label = { Text("Notes (${filteredNotes.size})") },
                            modifier = Modifier.testTag("palette_mode_notes"),
                        )
                        FilterChip(
                            selected = effectiveMode == PaletteMode.COMMANDS,
                            onClick = {
                                mode = PaletteMode.COMMANDS
                            },
                            label = { Text("> Commands") },
                            modifier = Modifier.testTag("palette_mode_commands"),
                        )
                    }

                    HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.6f))

                    // Animated content cross-slide between Notes & Commands
                    AnimatedContent(
                        targetState = effectiveMode,
                        transitionSpec = {
                            if (targetState == PaletteMode.COMMANDS) {
                                (slideInHorizontally { it / 5 } + fadeIn(tween(180))) togetherWith
                                    (slideOutHorizontally { -it / 5 } + fadeOut(tween(140)))
                            } else {
                                (slideInHorizontally { -it / 5 } + fadeIn(tween(180))) togetherWith
                                    (slideOutHorizontally { it / 5 } + fadeOut(tween(140)))
                            }
                        },
                        label = "palette_mode_content",
                    ) { activeMode ->
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 390.dp),
                            contentPadding = PaddingValues(vertical = 8.dp, horizontal = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            if (activeMode == PaletteMode.NOTES) {
                                items(filteredNotes, key = { it.note.id }) { item ->
                                    val isRecent = item.note.id in recentRank
                                    val ftMatch = fullTextById[item.note.id]
                                    val accent = syntax.collectionPalette[
                                        abs(item.note.collection.hashCode()) % syntax.collectionPalette.size
                                    ]
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .animateItem()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable {
                                                onDismiss()
                                                if (ftMatch != null && ftMatch.firstMatchQuery.isNotBlank()) {
                                                    onOpenNoteWithMatch(
                                                        item.note.id,
                                                        ftMatch.firstMatchQuery,
                                                        ftMatch.firstMatchLineIndex,
                                                    )
                                                } else {
                                                    onOpenNote(item.note.id)
                                                }
                                            }
                                            .padding(horizontal = 12.dp, vertical = 10.dp)
                                            .testTag("palette_note_${item.note.id}"),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(9.dp)
                                                .clip(CircleShape)
                                                .background(accent),
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                            ) {
                                                Text(
                                                    text = if (ftMatch != null && ftMatch.titleMatchRanges.isNotEmpty()) {
                                                        buildHighlightedText(
                                                            item.note.title,
                                                            ftMatch.titleMatchRanges,
                                                            colorScheme.primaryContainer,
                                                            colorScheme.onPrimaryContainer,
                                                        )
                                                    } else {
                                                        androidx.compose.ui.text.AnnotatedString(item.note.title)
                                                    },
                                                    style = MaterialTheme.typography.titleSmall,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                if (item.note.isPinned) {
                                                    Icon(
                                                        Icons.Rounded.PushPin,
                                                        contentDescription = "Pinned",
                                                        tint = colorScheme.primary,
                                                        modifier = Modifier.size(12.dp),
                                                    )
                                                } else if (isRecent && qLower.isEmpty()) {
                                                    Icon(
                                                        Icons.Outlined.History,
                                                        contentDescription = "Recent",
                                                        tint = colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.size(13.dp),
                                                    )
                                                }
                                            }
                                            val firstSnippet = ftMatch?.snippets?.firstOrNull()
                                            if (firstSnippet != null) {
                                                Text(
                                                    text = buildHighlightedText(
                                                        text = firstSnippet.text,
                                                        ranges = firstSnippet.highlightRanges,
                                                        highlightBg = colorScheme.primaryContainer,
                                                        highlightFg = colorScheme.onPrimaryContainer,
                                                    ),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            } else {
                                                Text(
                                                    text = item.note.collection + if (item.note.snippet.isNotBlank()) " · ${item.note.snippet}" else "",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                        if (ftMatch != null && ftMatch.matchCount > 0) {
                                            Spacer(Modifier.width(8.dp))
                                            Surface(
                                                shape = RoundedCornerShape(999.dp),
                                                color = colorScheme.secondaryContainer,
                                            ) {
                                                Text(
                                                    text = "${ftMatch.matchCount}",
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontFamily = JetBrainsMonoFontFamily,
                                                        fontSize = 10.sp,
                                                    ),
                                                    color = colorScheme.onSecondaryContainer,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                )
                                            }
                                        } else if (item.backlinkCount > 0) {
                                            Spacer(Modifier.width(8.dp))
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                            ) {
                                                Icon(
                                                    Icons.Outlined.Link,
                                                    contentDescription = null,
                                                    tint = colorScheme.primary,
                                                    modifier = Modifier.size(13.dp),
                                                )
                                                Text(
                                                    text = item.backlinkCount.toString(),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = colorScheme.primary,
                                                )
                                            }
                                        }
                                    }
                                }

                                if (effectiveQuery.isNotBlank() && !exactTitleMatch) {
                                    item(key = "create_new_from_query") {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(colorScheme.primaryContainer.copy(alpha = 0.5f))
                                                .clickable {
                                                    onDismiss()
                                                    onCreateNoteByTitle(effectiveQuery)
                                                }
                                                .padding(horizontal = 12.dp, vertical = 12.dp)
                                                .testTag("palette_create_note_row"),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(
                                                Icons.Outlined.Add,
                                                contentDescription = null,
                                                tint = colorScheme.onPrimaryContainer,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Spacer(Modifier.width(10.dp))
                                            Text(
                                                text = "Create note \"$effectiveQuery\"",
                                                style = MaterialTheme.typography.titleSmall,
                                                color = colorScheme.onPrimaryContainer,
                                            )
                                        }
                                    }
                                }

                                if (filteredNotes.isEmpty() && effectiveQuery.isBlank()) {
                                    item {
                                        Text(
                                            text = "No notes yet — type a title to create one.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(16.dp),
                                        )
                                    }
                                }
                            } else {
                                val grouped = filteredCommands.groupBy { it.group }
                                grouped.forEach { (groupName, groupItems) ->
                                    item(key = "group_$groupName") {
                                        Text(
                                            text = groupName.uppercase(),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colorScheme.primary,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 4.dp),
                                        )
                                    }
                                    items(groupItems, key = { it.id }) { cmd ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .animateItem()
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable {
                                                    onDismiss()
                                                    cmd.onExecute()
                                                }
                                                .padding(horizontal = 12.dp, vertical = 11.dp)
                                                .testTag("palette_cmd_${cmd.id}"),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(
                                                imageVector = cmd.icon,
                                                contentDescription = null,
                                                tint = colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(19.dp),
                                            )
                                            Spacer(Modifier.width(12.dp))
                                            Text(
                                                text = cmd.label,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = colorScheme.onSurface,
                                                modifier = Modifier.weight(1f),
                                            )
                                            cmd.shortcut?.let { keycap ->
                                                Surface(
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = colorScheme.surfaceContainerHigh,
                                                    border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                                                ) {
                                                    Text(
                                                        text = keycap,
                                                        style = MaterialTheme.typography.labelSmall.copy(
                                                            fontFamily = JetBrainsMonoFontFamily,
                                                            fontSize = 10.sp,
                                                        ),
                                                        color = colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                if (filteredCommands.isEmpty()) {
                                    item {
                                        Text(
                                            text = "No matching commands.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(16.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }
            }
        }
    }
}
