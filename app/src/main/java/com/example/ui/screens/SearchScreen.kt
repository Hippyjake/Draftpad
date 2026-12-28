package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.SourceType
import com.example.data.TagCount
import com.example.search.FullTextSearchResult
import com.example.search.SearchSnippet
import com.example.search.SearchSort
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalSyntaxColors
import com.example.viewmodel.SearchUiState
import kotlin.math.abs

@Composable
fun SearchScreen(
    state: SearchUiState,
    collections: Map<String, Int>,
    tagCounts: List<TagCount>,
    onQueryChange: (String) -> Unit,
    onSubmitQuery: () -> Unit,
    onAppendSyntaxToken: (String) -> Unit,
    onToggleSyntaxHints: () -> Unit,
    onTogglePinned: () -> Unit,
    onToggleDevice: () -> Unit,
    onSelectCollection: (String?) -> Unit,
    onSelectTag: (String?) -> Unit,
    onSortChange: (SearchSort) -> Unit,
    onClearAll: () -> Unit,
    onApplyRecentSearch: (String) -> Unit,
    onRemoveRecentSearch: (String) -> Unit,
    onClearRecentSearches: () -> Unit,
    onOpenResult: (noteId: String, matchQuery: String, lineIndex: Int) -> Unit,
    onCreateNoteByTitle: (String) -> Unit,
    onOpenQuickSwitcher: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    var collectionMenuOpen by remember { mutableStateOf(false) }
    var tagMenuOpen by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 840.dp)
            .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.height(10.dp))

        // Editorial Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Search",
                    style = MaterialTheme.typography.headlineLarge,
                    color = colorScheme.primary,
                )
                Text(
                    text = "Full-text across titles, bodies & tags",
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                )
            }
            IconButton(
                onClick = onOpenQuickSwitcher,
                modifier = Modifier.testTag("search_quick_switcher_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Terminal,
                    contentDescription = "Quick switcher and commands",
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        // Full-text Query Field
        OutlinedTextField(
            value = state.query,
            onValueChange = onQueryChange,
            placeholder = { Text("Search notes, \"exact phrase\", -exclude…") },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            },
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (state.query.isNotEmpty()) {
                        IconButton(
                            onClick = { onQueryChange("") },
                            modifier = Modifier.testTag("search_clear_query_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Clear search",
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
                    IconButton(
                        onClick = onToggleSyntaxHints,
                        modifier = Modifier.testTag("search_syntax_help_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.HelpOutline,
                            contentDescription = "Search syntax tips",
                            tint = if (state.showSyntaxHints) colorScheme.primary else colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSubmitQuery() }),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = colorScheme.primary,
                unfocusedBorderColor = colorScheme.outlineVariant,
                focusedContainerColor = colorScheme.surface,
                unfocusedContainerColor = colorScheme.surfaceContainerLow,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("full_text_search_input"),
        )

        // Subtle Syntax Help Strip
        AnimatedVisibility(
            visible = state.showSyntaxHints,
            enter = expandVertically(tween(200)) + fadeIn(tween(180)),
            exit = shrinkVertically(tween(160)) + fadeOut(tween(140)),
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SyntaxHintPill(label = "\"exact phrase\"", onClick = { onAppendSyntaxToken("\"\"") })
                    SyntaxHintPill(label = "-exclude", onClick = { onAppendSyntaxToken("-") })
                    SyntaxHintPill(label = "tag:", onClick = { onAppendSyntaxToken("tag:") })
                    SyntaxHintPill(label = "col:", onClick = { onAppendSyntaxToken("col:") })
                    SyntaxHintPill(label = "is:pinned", onClick = { onAppendSyntaxToken("is:pinned") })
                }
            }
        }

        // Filter Chips Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(
                selected = state.pinnedOnly,
                onClick = onTogglePinned,
                label = { Text("Pinned") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.PushPin,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = colorScheme.primaryContainer,
                    selectedLabelColor = colorScheme.onPrimaryContainer,
                ),
                modifier = Modifier.testTag("search_filter_pinned"),
            )
            FilterChip(
                selected = state.deviceOnly,
                onClick = onToggleDevice,
                label = { Text("Device") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Smartphone,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = colorScheme.primaryContainer,
                    selectedLabelColor = colorScheme.onPrimaryContainer,
                ),
                modifier = Modifier.testTag("search_filter_device"),
            )
            Box {
                FilterChip(
                    selected = state.selectedCollection != null,
                    onClick = { collectionMenuOpen = true },
                    label = { Text(state.selectedCollection ?: "Collection") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Folder,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    trailingIcon = if (state.selectedCollection != null) {
                        {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Clear collection",
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(16.dp)
                                    .clickable { onSelectCollection(null) },
                            )
                        }
                    } else null,
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = colorScheme.primaryContainer,
                        selectedLabelColor = colorScheme.onPrimaryContainer,
                    ),
                    modifier = Modifier.testTag("search_filter_collection"),
                )
                DropdownMenu(
                    expanded = collectionMenuOpen,
                    onDismissRequest = { collectionMenuOpen = false },
                ) {
                    if (state.selectedCollection != null) {
                        DropdownMenuItem(
                            text = { Text("All collections") },
                            onClick = {
                                collectionMenuOpen = false
                                onSelectCollection(null)
                            },
                        )
                        HorizontalDivider()
                    }
                    collections.keys.forEach { col ->
                        DropdownMenuItem(
                            text = { Text("$col (${collections[col] ?: 0})") },
                            onClick = {
                                collectionMenuOpen = false
                                onSelectCollection(col)
                            },
                        )
                    }
                }
            }
            Box {
                FilterChip(
                    selected = state.selectedTag != null,
                    onClick = { tagMenuOpen = true },
                    label = { Text(state.selectedTag?.let { "#$it" } ?: "Tag") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Tag,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    trailingIcon = if (state.selectedTag != null) {
                        {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Clear tag",
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(16.dp)
                                    .clickable { onSelectTag(null) },
                            )
                        }
                    } else null,
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = colorScheme.primaryContainer,
                        selectedLabelColor = colorScheme.onPrimaryContainer,
                    ),
                    modifier = Modifier.testTag("search_filter_tag"),
                )
                DropdownMenu(
                    expanded = tagMenuOpen,
                    onDismissRequest = { tagMenuOpen = false },
                ) {
                    if (state.selectedTag != null) {
                        DropdownMenuItem(
                            text = { Text("All tags") },
                            onClick = {
                                tagMenuOpen = false
                                onSelectTag(null)
                            },
                        )
                        HorizontalDivider()
                    }
                    if (tagCounts.isEmpty()) {
                        DropdownMenuItem(
                            text = { Text("No tags yet") },
                            enabled = false,
                            onClick = {},
                        )
                    } else {
                        tagCounts.take(20).forEach { t ->
                            DropdownMenuItem(
                                text = { Text("#${t.tagPath} (${t.count})") },
                                onClick = {
                                    tagMenuOpen = false
                                    onSelectTag(t.tagPath)
                                },
                            )
                        }
                    }
                }
            }
            if (state.hasActiveCriteria) {
                TextButton(
                    onClick = onClearAll,
                    modifier = Modifier.testTag("search_clear_all_button"),
                ) {
                    Text("Reset")
                }
            }
        }

        // Subtle loading indicator during search execution
        AnimatedVisibility(visible = state.isSearching) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
                color = colorScheme.primary,
                trackColor = colorScheme.surfaceContainerHigh,
            )
        }

        if (!state.hasActiveCriteria) {
            SearchIdleView(
                recentSearches = state.recentSearches,
                collections = collections,
                tagCounts = tagCounts,
                onApplyRecent = onApplyRecentSearch,
                onRemoveRecent = onRemoveRecentSearch,
                onClearRecents = onClearRecentSearches,
                onPickCollection = onSelectCollection,
                onPickTag = onSelectTag,
            )
        } else {
            // Result Count & Sort Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                AnimatedContent(
                    targetState = Triple(state.results.size, state.totalMatches, state.parsedQuery.hasTextCriteria),
                    transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(120)) },
                    label = "search_summary",
                ) { (noteCount, matchTotal, hasText) ->
                    val label = when {
                        noteCount == 0 -> "No matches"
                        hasText -> "$noteCount ${if (noteCount == 1) "note" else "notes"} · $matchTotal ${if (matchTotal == 1) "match" else "matches"}"
                        else -> "$noteCount ${if (noteCount == 1) "note" else "notes"}"
                    }
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = colorScheme.onSurfaceVariant,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SearchSort.entries.forEach { sortOption ->
                        val selected = state.sort == sortOption
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (selected) colorScheme.secondaryContainer else Color.Transparent,
                            border = BorderStroke(
                                1.dp,
                                if (selected) colorScheme.secondaryContainer else colorScheme.outlineVariant,
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(999.dp))
                                .clickable { onSortChange(sortOption) }
                                .testTag("search_sort_${sortOption.name.lowercase()}"),
                        ) {
                            Text(
                                text = sortOption.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) colorScheme.onSecondaryContainer else colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
            }

            if (state.results.isEmpty() && !state.isSearching) {
                SearchEmptyResultsState(
                    rawQuery = state.query.trim(),
                    onClearAll = onClearAll,
                    onCreateNote = onCreateNoteByTitle,
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 6.dp, bottom = 104.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(state.results, key = { it.note.note.id }) { item ->
                        SearchResultCard(
                            result = item,
                            onOpenHeader = {
                                onSubmitQuery()
                                onOpenResult(item.note.note.id, item.firstMatchQuery, item.firstMatchLineIndex)
                            },
                            onOpenSnippet = { snippet ->
                                onSubmitQuery()
                                onOpenResult(item.note.note.id, item.firstMatchQuery, snippet.lineIndex)
                            },
                            onTagClick = onSelectTag,
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SyntaxHintPill(
    label: String,
    onClick: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = colorScheme.surface,
        border = BorderStroke(1.dp, colorScheme.outlineVariant),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
            color = colorScheme.primary,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchIdleView(
    recentSearches: List<String>,
    collections: Map<String, Int>,
    tagCounts: List<TagCount>,
    onApplyRecent: (String) -> Unit,
    onRemoveRecent: (String) -> Unit,
    onClearRecents: () -> Unit,
    onPickCollection: (String) -> Unit,
    onPickTag: (String) -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 8.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        if (recentSearches.isNotEmpty()) {
            item(key = "recent_searches") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "RECENT SEARCHES",
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                        )
                        TextButton(onClick = onClearRecents) {
                            Text("Clear", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        recentSearches.forEach { q ->
                            InputChip(
                                selected = false,
                                onClick = { onApplyRecent(q) },
                                label = { Text(q, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Outlined.History,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                                trailingIcon = {
                                    Icon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = "Remove recent search",
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .size(15.dp)
                                            .clickable { onRemoveRecent(q) },
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }

        item(key = "quick_collections") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "BROWSE COLLECTIONS",
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    collections.entries.filter { it.value > 0 }.forEach { (col, count) ->
                        FilterChip(
                            selected = false,
                            onClick = { onPickCollection(col) },
                            label = { Text("$col ($count)") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.Folder,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                        )
                    }
                }
            }
        }

        if (tagCounts.isNotEmpty()) {
            item(key = "quick_tags") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "POPULAR TAGS",
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        tagCounts.take(12).forEach { tag ->
                            FilterChip(
                                selected = false,
                                onClick = { onPickTag(tag.tagPath) },
                                label = { Text("#${tag.tagPath} (${tag.count})") },
                            )
                        }
                    }
                }
            }
        }

        item(key = "search_tips_card") {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "Power Search Tips",
                        style = MaterialTheme.typography.titleSmall,
                        color = colorScheme.onSurface,
                    )
                    Text(
                        text = "Use \"exact quotes\" for phrases, -word to exclude matches, tag:name or col:folder to scope results, and is:pinned for favorites.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchResultCard(
    result: FullTextSearchResult,
    onOpenHeader: () -> Unit,
    onOpenSnippet: (SearchSnippet) -> Unit,
    onTagClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val syntax = LocalSyntaxColors.current
    val item = result.note
    val collectionAccent = remember(item.note.collection, syntax.collectionPalette) {
        syntax.collectionPalette[abs(item.note.collection.hashCode()) % syntax.collectionPalette.size]
    }
    val highlightBg = colorScheme.primaryContainer
    val highlightFg = colorScheme.onPrimaryContainer

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colorScheme.surface,
        tonalElevation = 1.dp,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.68f)),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onOpenHeader)
            .testTag("search_result_${item.note.id}"),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            // Header row: collection dot, badges, match count
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(collectionAccent),
                    )
                    Text(
                        text = item.note.collection,
                        style = MaterialTheme.typography.labelSmall,
                        color = collectionAccent,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (item.note.sourceType == SourceType.LINKED_DEVICE) {
                        Icon(
                            imageVector = Icons.Outlined.Smartphone,
                            contentDescription = "Linked device file",
                            tint = colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                    if (item.note.isPinned) {
                        Icon(
                            imageVector = Icons.Rounded.PushPin,
                            contentDescription = "Pinned",
                            tint = colorScheme.primary,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }
                if (result.matchCount > 0) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = colorScheme.secondaryContainer,
                    ) {
                        Text(
                            text = "${result.matchCount} ${if (result.matchCount == 1) "match" else "matches"}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.sp,
                            ),
                            color = colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            // Highlighted title
            Text(
                text = buildHighlightedText(
                    text = item.note.title,
                    ranges = result.titleMatchRanges,
                    highlightBg = highlightBg,
                    highlightFg = highlightFg,
                ),
                style = MaterialTheme.typography.titleMedium,
                color = colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            // Context Snippets
            if (result.snippets.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    result.snippets.forEach { snippet ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onOpenSnippet(snippet) },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "L${snippet.lineNumber}",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 10.sp,
                                    ),
                                    color = colorScheme.primary,
                                    modifier = Modifier.padding(top = 2.dp),
                                )
                                Text(
                                    text = buildHighlightedText(
                                        text = snippet.text,
                                        ranges = snippet.highlightRanges,
                                        highlightBg = highlightBg,
                                        highlightFg = highlightFg,
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }

            if (item.tags.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .padding(top = 10.dp)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    item.tags.take(4).forEach { tag ->
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = syntax.tagBg,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(999.dp))
                                .clickable { onTagClick(tag) },
                        ) {
                            Text(
                                text = "#$tag",
                                style = MaterialTheme.typography.labelSmall,
                                color = syntax.tagText,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchEmptyResultsState(
    rawQuery: String,
    onClearAll: () -> Unit,
    onCreateNote: (String) -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Outlined.Search,
            contentDescription = null,
            tint = colorScheme.outline,
            modifier = Modifier.size(44.dp),
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = "No matching notes",
            style = MaterialTheme.typography.headlineSmall,
            color = colorScheme.onSurface,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Try loosening quotes, removing -exclusions, or clearing filters.",
            style = MaterialTheme.typography.bodyMedium,
            color = colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(
                onClick = onClearAll,
                modifier = Modifier.testTag("search_empty_clear_button"),
            ) {
                Text("Clear filters")
            }
            if (rawQuery.isNotBlank() && !rawQuery.startsWith("-")) {
                TextButton(
                    onClick = { onCreateNote(rawQuery.trim('"')) },
                    modifier = Modifier.testTag("search_empty_create_button"),
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Create note")
                }
            }
        }
    }
}

fun buildHighlightedText(
    text: String,
    ranges: List<IntRange>,
    highlightBg: Color,
    highlightFg: Color,
): AnnotatedString = buildAnnotatedString {
    append(text)
    for (range in ranges) {
        val start = range.first.coerceIn(0, text.length)
        val endExclusive = (range.last + 1).coerceIn(start, text.length)
        if (endExclusive > start) {
            addStyle(
                style = SpanStyle(
                    background = highlightBg,
                    color = highlightFg,
                    fontWeight = FontWeight.SemiBold,
                ),
                start = start,
                end = endExclusive,
            )
        }
    }
}
