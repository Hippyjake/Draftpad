package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddLink
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.AttachmentStore
import com.example.data.BacklinkItem
import com.example.data.OutgoingLinkItem
import com.example.data.UnlinkedMention
import com.example.markdown.CalloutType
import com.example.markdown.MdBlock
import com.example.markdown.MdInline
import com.example.markdown.ParsedDocument
import com.example.markdown.SyntaxHighlighter
import com.example.markdown.TableAlignment
import com.example.ui.theme.FrauncesFontFamily
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalSyntaxColors
import com.example.ui.theme.SyntaxColors
import kotlinx.coroutines.delay

@Composable
fun MarkdownPreview(
    parsed: ParsedDocument,
    knownTitlesLower: Set<String>,
    backlinks: List<BacklinkItem>,
    outgoingLinks: List<OutgoingLinkItem>,
    unlinkedMentions: List<UnlinkedMention>,
    showCodeLineNumbers: Boolean,
    onToggleTask: (Int) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onTagClick: (String) -> Unit,
    onBacklinkClick: (String) -> Unit,
    onConvertMention: (UnlinkedMention) -> Unit,
    onCopiedCode: () -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    attachmentStore: AttachmentStore? = null,
    onPhotoClick: (fileName: String, caption: String) -> Unit = { _, _ -> },
) {
    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .testTag("markdown_preview_list"),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (parsed.blocks.isEmpty()) {
            item {
                Text(
                    text = "Start writing in Edit mode to see your formatted Markdown, syntax-highlighted code, tables, and wiki links here.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 24.dp),
                )
            }
        } else {
            itemsIndexed(parsed.blocks, key = { idx, b -> "${idx}_${b.startLine}_${b::class.simpleName}" }) { _, block ->
                RenderBlock(
                    block = block,
                    knownTitlesLower = knownTitlesLower,
                    showCodeLineNumbers = showCodeLineNumbers,
                    attachmentStore = attachmentStore,
                    onPhotoClick = onPhotoClick,
                    onToggleTask = onToggleTask,
                    onWikiLinkClick = onWikiLinkClick,
                    onTagClick = onTagClick,
                    onCopiedCode = onCopiedCode,
                )
            }
        }

        // Collapsible Wiki Connections Panel (Backlinks / Outgoing / Unlinked Mentions)
        if (backlinks.isNotEmpty() || outgoingLinks.isNotEmpty() || unlinkedMentions.isNotEmpty()) {
            item(key = "wiki_connections_panel") {
                Spacer(Modifier.height(10.dp))
                WikiConnectionsPanel(
                    backlinks = backlinks,
                    outgoingLinks = outgoingLinks,
                    unlinkedMentions = unlinkedMentions,
                    onOpenDocId = onBacklinkClick,
                    onWikiLinkClick = onWikiLinkClick,
                    onConvertMention = onConvertMention,
                )
            }
        }

        item { Spacer(Modifier.height(48.dp)) }
    }
}

@Composable
private fun RenderBlock(
    block: MdBlock,
    knownTitlesLower: Set<String>,
    showCodeLineNumbers: Boolean,
    attachmentStore: AttachmentStore?,
    onPhotoClick: (fileName: String, caption: String) -> Unit,
    onToggleTask: (Int) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onTagClick: (String) -> Unit,
    onCopiedCode: () -> Unit,
) {
    val syntax = LocalSyntaxColors.current
    val colorScheme = MaterialTheme.colorScheme

    when (block) {
        is MdBlock.Heading -> {
            val style = when (block.level) {
                1 -> MaterialTheme.typography.displayMedium.copy(
                    fontFamily = FrauncesFontFamily,
                    color = colorScheme.primary,
                )
                2 -> MaterialTheme.typography.headlineMedium.copy(
                    fontFamily = FrauncesFontFamily,
                    color = colorScheme.primary,
                )
                3 -> MaterialTheme.typography.headlineSmall.copy(
                    color = colorScheme.onSurface,
                )
                4 -> MaterialTheme.typography.titleMedium.copy(
                    color = colorScheme.onSurface,
                )
                else -> MaterialTheme.typography.titleSmall.copy(
                    color = colorScheme.onSurfaceVariant,
                )
            }
            Column(modifier = Modifier.fillMaxWidth().padding(top = if (block.level <= 2) 10.dp else 4.dp)) {
                RichInlineText(
                    inlines = block.inlines,
                    style = style,
                    knownTitlesLower = knownTitlesLower,
                    onWikiLinkClick = onWikiLinkClick,
                    onTagClick = onTagClick,
                )
                if (block.level == 2) {
                    Spacer(Modifier.height(4.dp))
                    HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.7f))
                }
            }
        }

        is MdBlock.Paragraph -> {
            RichInlineText(
                inlines = block.inlines,
                style = MaterialTheme.typography.bodyLarge.copy(color = colorScheme.onSurface),
                knownTitlesLower = knownTitlesLower,
                onWikiLinkClick = onWikiLinkClick,
                onTagClick = onTagClick,
            )
        }

        is MdBlock.CodeBlock -> {
            CodeBlockCard(
                language = block.language,
                code = block.code,
                showLineNumbers = showCodeLineNumbers,
                onCopied = onCopiedCode,
            )
        }

        is MdBlock.Blockquote -> {
            val accent = when (block.calloutType) {
                CalloutType.NOTE -> syntax.calloutNote
                CalloutType.TIP -> syntax.calloutTip
                CalloutType.WARNING, CalloutType.CAUTION -> syntax.calloutWarning
                CalloutType.IMPORTANT -> syntax.calloutImportant
                null -> colorScheme.primary
            }
            val icon = when (block.calloutType) {
                CalloutType.NOTE -> Icons.Outlined.Info
                CalloutType.TIP -> Icons.Outlined.Lightbulb
                CalloutType.WARNING, CalloutType.CAUTION -> Icons.Outlined.WarningAmber
                CalloutType.IMPORTANT -> Icons.Outlined.Info
                null -> null
            }
            Surface(
                shape = RoundedCornerShape(topEnd = 12.dp, bottomEnd = 12.dp, topStart = 4.dp, bottomStart = 4.dp),
                color = if (block.calloutType != null) accent.copy(alpha = 0.08f) else colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(modifier = Modifier.height(IntrinsicSize.Min)) {
                    Box(
                        modifier = Modifier
                            .width(4.dp)
                            .fillMaxHeight()
                            .background(accent),
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (block.calloutType != null && icon != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = block.calloutType.title,
                                    tint = accent,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = block.calloutType.title.uppercase(),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = accent,
                                )
                            }
                        }
                        block.blocks.forEach { inner ->
                            RenderBlock(
                                block = inner,
                                knownTitlesLower = knownTitlesLower,
                                showCodeLineNumbers = showCodeLineNumbers,
                                attachmentStore = attachmentStore,
                                onPhotoClick = onPhotoClick,
                                onToggleTask = onToggleTask,
                                onWikiLinkClick = onWikiLinkClick,
                                onTagClick = onTagClick,
                                onCopiedCode = onCopiedCode,
                            )
                        }
                    }
                }
            }
        }

        is MdBlock.BulletOrTaskList -> {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                block.items.forEach { item ->
                    val startPad = (item.indentLevel * 18).dp
                    if (item.isTask) {
                        val iconScale by animateFloatAsState(
                            targetValue = if (item.isChecked) 1.0f else 0.94f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMedium,
                            ),
                            label = "task_check_scale",
                        )
                        val textColor by animateColorAsState(
                            targetValue = if (item.isChecked) colorScheme.onSurfaceVariant else colorScheme.onSurface,
                            animationSpec = tween(180),
                            label = "task_text_color",
                        )
                        val iconColor by animateColorAsState(
                            targetValue = if (item.isChecked) colorScheme.primary else colorScheme.onSurfaceVariant,
                            animationSpec = tween(180),
                            label = "task_icon_color",
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = startPad)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onToggleTask(item.sourceLine) }
                                .padding(vertical = 4.dp, horizontal = 2.dp)
                                .testTag("task_item_${item.sourceLine}"),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Icon(
                                imageVector = if (item.isChecked) Icons.Outlined.CheckBox else Icons.Outlined.CheckBoxOutlineBlank,
                                contentDescription = if (item.isChecked) "Completed task" else "Incomplete task",
                                tint = iconColor,
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(21.dp)
                                    .graphicsLayer {
                                        scaleX = iconScale
                                        scaleY = iconScale
                                    },
                            )
                            Spacer(Modifier.width(10.dp))
                            RichInlineText(
                                inlines = item.content,
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    color = textColor,
                                    textDecoration = if (item.isChecked) TextDecoration.LineThrough else TextDecoration.None,
                                ),
                                knownTitlesLower = knownTitlesLower,
                                onWikiLinkClick = onWikiLinkClick,
                                onTagClick = onTagClick,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = startPad),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Text(
                                text = "•",
                                style = MaterialTheme.typography.bodyLarge,
                                color = colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(end = 10.dp),
                            )
                            RichInlineText(
                                inlines = item.content,
                                style = MaterialTheme.typography.bodyLarge.copy(color = colorScheme.onSurface),
                                knownTitlesLower = knownTitlesLower,
                                onWikiLinkClick = onWikiLinkClick,
                                onTagClick = onTagClick,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }

        is MdBlock.OrderedList -> {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                block.items.forEachIndexed { idx, item ->
                    val startPad = (item.indentLevel * 18).dp
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = startPad),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text(
                            text = "${item.orderedNumber ?: (idx + 1)}.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .width(26.dp)
                                .padding(end = 6.dp),
                        )
                        RichInlineText(
                            inlines = item.content,
                            style = MaterialTheme.typography.bodyLarge.copy(color = colorScheme.onSurface),
                            knownTitlesLower = knownTitlesLower,
                            onWikiLinkClick = onWikiLinkClick,
                            onTagClick = onTagClick,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        is MdBlock.Table -> {
            Surface(
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, colorScheme.outlineVariant),
                color = colorScheme.surface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    // Header
                    Row(modifier = Modifier.background(colorScheme.surfaceContainer)) {
                        block.headers.forEachIndexed { idx, cell ->
                            val align = when (block.alignments.getOrElse(idx) { TableAlignment.LEFT }) {
                                TableAlignment.LEFT -> TextAlign.Start
                                TableAlignment.CENTER -> TextAlign.Center
                                TableAlignment.RIGHT -> TextAlign.End
                            }
                            Box(
                                modifier = Modifier
                                    .width(136.dp)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                            ) {
                                RichInlineText(
                                    inlines = cell,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        color = colorScheme.primary,
                                        textAlign = align,
                                    ),
                                    knownTitlesLower = knownTitlesLower,
                                    onWikiLinkClick = onWikiLinkClick,
                                    onTagClick = onTagClick,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = colorScheme.outlineVariant)
                    block.rows.forEachIndexed { rIdx, row ->
                        Row(
                            modifier = Modifier.background(
                                if (rIdx % 2 == 1) colorScheme.surfaceContainerLow.copy(alpha = 0.55f)
                                else colorScheme.surface,
                            ),
                        ) {
                            row.forEachIndexed { idx, cell ->
                                val align = when (block.alignments.getOrElse(idx) { TableAlignment.LEFT }) {
                                    TableAlignment.LEFT -> TextAlign.Start
                                    TableAlignment.CENTER -> TextAlign.Center
                                    TableAlignment.RIGHT -> TextAlign.End
                                }
                                Box(
                                    modifier = Modifier
                                        .width(136.dp)
                                        .padding(horizontal = 12.dp, vertical = 9.dp),
                                ) {
                                    RichInlineText(
                                        inlines = cell,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            color = colorScheme.onSurface,
                                            textAlign = align,
                                        ),
                                        knownTitlesLower = knownTitlesLower,
                                        onWikiLinkClick = onWikiLinkClick,
                                        onTagClick = onTagClick,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }
                        if (rIdx < block.rows.lastIndex) {
                            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.55f))
                        }
                    }
                }
            }
        }

        is MdBlock.Image -> {
            val trimmedUrl = block.url.trim()
            if (trimmedUrl.startsWith("attachment://", ignoreCase = true)) {
                val fileName = trimmedUrl.removePrefix("attachment://").substringAfterLast('/')
                AttachmentImageCard(
                    fileName = fileName,
                    caption = block.alt,
                    attachmentStore = attachmentStore,
                    onClick = { onPhotoClick(fileName, block.alt) },
                )
            } else {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.65f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Link,
                            contentDescription = null,
                            tint = colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = block.alt.ifBlank { trimmedUrl },
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        is MdBlock.HorizontalRule -> {
            HorizontalDivider(
                color = colorScheme.outlineVariant,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun CodeBlockCard(
    language: String,
    code: String,
    showLineNumbers: Boolean,
    onCopied: () -> Unit,
) {
    val syntax = LocalSyntaxColors.current
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1500)
            copied = false
        }
    }

    val highlighted = remember(code, language, syntax) {
        SyntaxHighlighter.highlightToAnnotatedString(code, language, syntax)
    }
    val lineCount = remember(code) { code.count { it == '\n' } + 1 }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = syntax.codeBackground,
        border = BorderStroke(1.dp, syntax.codeBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(syntax.codeHeaderBackground)
                    .padding(start = 14.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = language.ifBlank { "code" }.uppercase(),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        letterSpacing = 0.8.sp,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                IconButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(code))
                        copied = true
                        onCopied()
                    },
                    modifier = Modifier.testTag("copy_code_button"),
                ) {
                    AnimatedContent(
                        targetState = copied,
                        transitionSpec = {
                            (scaleIn(spring(dampingRatio = Spring.DampingRatioMediumBouncy)) + fadeIn(tween(120))) togetherWith
                                (scaleOut(tween(100)) + fadeOut(tween(100)))
                        },
                        label = "copy_icon_morph",
                    ) { isCopied ->
                        Icon(
                            imageVector = if (isCopied) Icons.Outlined.Check else Icons.Outlined.ContentCopy,
                            contentDescription = if (isCopied) "Copied" else "Copy code",
                            tint = if (isCopied) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                if (showLineNumbers) {
                    val gutterText = (1..lineCount).joinToString("\n")
                    Text(
                        text = gutterText,
                        style = TextStyle(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 13.sp,
                            lineHeight = 20.sp,
                            color = syntax.comment.copy(alpha = 0.7f),
                            textAlign = TextAlign.End,
                        ),
                        modifier = Modifier.padding(end = 14.dp),
                    )
                }
                Text(
                    text = highlighted,
                    style = TextStyle(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                )
            }
        }
    }
}

@Suppress("DEPRECATION")
@Composable
private fun RichInlineText(
    inlines: List<MdInline>,
    style: TextStyle,
    knownTitlesLower: Set<String>,
    onWikiLinkClick: (String) -> Unit,
    onTagClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val syntax = LocalSyntaxColors.current
    val colorScheme = MaterialTheme.colorScheme
    val uriHandler = LocalUriHandler.current

    val annotated = remember(inlines, syntax, colorScheme, knownTitlesLower) {
        buildAnnotatedString {
            appendInlines(
                inlines = inlines,
                syntax = syntax,
                linkColor = colorScheme.primary,
                knownTitlesLower = knownTitlesLower,
            )
        }
    }

    ClickableText(
        text = annotated,
        style = style,
        modifier = modifier,
        onClick = { offset ->
            annotated.getStringAnnotations(tag = "WIKI", start = offset, end = offset)
                .firstOrNull()?.let { ann ->
                    onWikiLinkClick(ann.item)
                    return@ClickableText
                }
            annotated.getStringAnnotations(tag = "TAG", start = offset, end = offset)
                .firstOrNull()?.let { ann ->
                    onTagClick(ann.item)
                    return@ClickableText
                }
            annotated.getStringAnnotations(tag = "URL", start = offset, end = offset)
                .firstOrNull()?.let { ann ->
                    runCatching { uriHandler.openUri(ann.item) }
                }
        },
    )
}

private fun AnnotatedString.Builder.appendInlines(
    inlines: List<MdInline>,
    syntax: SyntaxColors,
    linkColor: androidx.compose.ui.graphics.Color,
    knownTitlesLower: Set<String>,
) {
    for (item in inlines) {
        when (item) {
            is MdInline.Text -> append(item.text)
            is MdInline.Bold -> {
                pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                appendInlines(item.children, syntax, linkColor, knownTitlesLower)
                pop()
            }
            is MdInline.Italic -> {
                pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                appendInlines(item.children, syntax, linkColor, knownTitlesLower)
                pop()
            }
            is MdInline.BoldItalic -> {
                pushStyle(SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic))
                appendInlines(item.children, syntax, linkColor, knownTitlesLower)
                pop()
            }
            is MdInline.Strikethrough -> {
                pushStyle(SpanStyle(textDecoration = TextDecoration.LineThrough))
                appendInlines(item.children, syntax, linkColor, knownTitlesLower)
                pop()
            }
            is MdInline.InlineCode -> {
                pushStyle(
                    SpanStyle(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 13.5.sp,
                        color = syntax.number,
                        background = syntax.codeBackground,
                    )
                )
                append(" ${item.code} ")
                pop()
            }
            is MdInline.Link -> {
                pushStringAnnotation(tag = "URL", annotation = item.url)
                pushStyle(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline))
                appendInlines(item.text, syntax, linkColor, knownTitlesLower)
                pop()
                pop()
            }
            is MdInline.Image -> {
                pushStyle(SpanStyle(color = syntax.tagText, background = syntax.tagBg, fontStyle = FontStyle.Italic))
                append(" [Image: ${item.alt.ifBlank { "attachment" }}] ")
                pop()
            }
            is MdInline.WikiLink -> {
                val resolved = knownTitlesLower.isEmpty() || item.target.lowercase() in knownTitlesLower
                val fg = if (resolved) syntax.wikiLinkResolved else syntax.wikiLinkUnresolved
                val bg = if (resolved) syntax.wikiLinkResolvedBg else syntax.wikiLinkUnresolvedBg
                pushStringAnnotation(tag = "WIKI", annotation = item.target)
                pushStyle(
                    SpanStyle(
                        color = fg,
                        background = bg,
                        fontWeight = FontWeight.SemiBold,
                        textDecoration = if (resolved) TextDecoration.None else TextDecoration.Underline,
                    )
                )
                append(" ${item.display} ")
                pop()
                pop()
            }
            is MdInline.Tag -> {
                pushStringAnnotation(tag = "TAG", annotation = item.path)
                pushStyle(
                    SpanStyle(
                        color = syntax.tagText,
                        background = syntax.tagBg,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.5.sp,
                    )
                )
                append(" #${item.path} ")
                pop()
                pop()
            }
        }
    }
}

@Composable
private fun WikiConnectionsPanel(
    backlinks: List<BacklinkItem>,
    outgoingLinks: List<OutgoingLinkItem>,
    unlinkedMentions: List<UnlinkedMention>,
    onOpenDocId: (String) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onConvertMention: (UnlinkedMention) -> Unit,
) {
    var expanded by remember { mutableStateOf(true) }
    val colorScheme = MaterialTheme.colorScheme

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Link,
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Connections (${backlinks.size} backlinks · ${outgoingLinks.size} outgoing)",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(),
                exit = shrinkVertically(),
            ) {
                Column(
                    modifier = Modifier.padding(top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (backlinks.isNotEmpty()) {
                        Text(
                            text = "Linked Mentions",
                            style = MaterialTheme.typography.labelMedium,
                            color = colorScheme.onSurfaceVariant,
                        )
                        backlinks.forEach { b ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = colorScheme.surface,
                                border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.5f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onOpenDocId(b.sourceDocId) },
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = b.sourceTitle,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = colorScheme.primary,
                                    )
                                    if (b.snippet.isNotBlank()) {
                                        Text(
                                            text = b.snippet,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (outgoingLinks.isNotEmpty()) {
                        Text(
                            text = "Outgoing Links",
                            style = MaterialTheme.typography.labelMedium,
                            color = colorScheme.onSurfaceVariant,
                        )
                        outgoingLinks.forEach { out ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = colorScheme.surface,
                                border = BorderStroke(
                                    1.dp,
                                    if (out.resolvedDocId != null) colorScheme.outlineVariant.copy(alpha = 0.5f)
                                    else colorScheme.tertiary.copy(alpha = 0.55f),
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onWikiLinkClick(out.targetTitle) },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = out.targetTitle,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (out.resolvedDocId != null) colorScheme.onSurface else colorScheme.tertiary,
                                    )
                                    Text(
                                        text = if (out.resolvedDocId != null) "Open" else "Create",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (out.resolvedDocId != null) colorScheme.primary else colorScheme.tertiary,
                                    )
                                }
                            }
                        }
                    }

                    if (unlinkedMentions.isNotEmpty()) {
                        Text(
                            text = "Unlinked Mentions",
                            style = MaterialTheme.typography.labelMedium,
                            color = colorScheme.onSurfaceVariant,
                        )
                        unlinkedMentions.forEach { m ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = colorScheme.surface,
                                border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.5f)),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(text = m.sourceTitle, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            text = m.snippet,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                        )
                                    }
                                    TextButton(onClick = { onConvertMention(m) }) {
                                        Icon(
                                            imageVector = Icons.Outlined.AddLink,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text("Link")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
