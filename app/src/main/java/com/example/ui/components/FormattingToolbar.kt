package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FormatIndentIncrease
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DataObject
import androidx.compose.material.icons.outlined.FormatBold
import androidx.compose.material.icons.outlined.FormatItalic
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.FormatStrikethrough
import androidx.compose.material.icons.outlined.HorizontalRule
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material.icons.outlined.Title
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.viewmodel.FormatAction
import com.example.viewmodel.SlashCommandKind
import com.example.viewmodel.SlashCommandState
import com.example.viewmodel.WikiAutocompleteState

@Composable
fun FormattingToolbarWithAutocomplete(
    autocomplete: WikiAutocompleteState?,
    slashCommand: SlashCommandState?,
    onSelectAutocomplete: (String) -> Unit,
    onSelectSlashCommand: (SlashCommandKind) -> Unit,
    onAction: (FormatAction) -> Unit,
    onAddPhoto: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = colorScheme.surfaceContainer,
        tonalElevation = 2.dp,
    ) {
        Column {
            // Animated [[ wiki link autocomplete suggestion strip
            AnimatedVisibility(
                visible = autocomplete != null,
                enter = expandVertically(tween(180)) + fadeIn(tween(160)),
                exit = shrinkVertically(tween(140)) + fadeOut(tween(120)),
            ) {
                autocomplete?.let { ac ->
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Link:",
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.onSurfaceVariant,
                            )
                            ac.suggestions.forEach { title ->
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = colorScheme.primaryContainer,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .clickable { onSelectAutocomplete(title) }
                                        .testTag("wiki_ac_$title"),
                                ) {
                                    Text(
                                        text = title,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                    )
                                }
                            }
                            if (ac.query.isNotBlank() && ac.suggestions.none { it.equals(ac.query, ignoreCase = true) }) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = colorScheme.tertiaryContainer,
                                    border = BorderStroke(1.dp, colorScheme.tertiary.copy(alpha = 0.45f)),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .clickable { onSelectAutocomplete(ac.query) },
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Add,
                                            contentDescription = null,
                                            tint = colorScheme.onTertiaryContainer,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = "Link \"${ac.query}\"",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = colorScheme.onTertiaryContainer,
                                        )
                                    }
                                }
                            }
                        }
                        HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.6f))
                    }
                }
            }

            // Animated "/" slash command strip
            AnimatedVisibility(
                visible = slashCommand != null,
                enter = expandVertically(tween(180)) + fadeIn(tween(160)),
                exit = shrinkVertically(tween(140)) + fadeOut(tween(120)),
            ) {
                slashCommand?.let { sc ->
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "/",
                                style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                            )
                            sc.items.forEach { cmd ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = colorScheme.secondaryContainer.copy(alpha = 0.78f),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { onSelectSlashCommand(cmd) }
                                        .testTag("slash_cmd_${cmd.key}"),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Icon(
                                            imageVector = slashIcon(cmd),
                                            contentDescription = null,
                                            tint = colorScheme.onSecondaryContainer,
                                            modifier = Modifier.size(15.dp),
                                        )
                                        Text(
                                            text = cmd.label,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = colorScheme.onSecondaryContainer,
                                        )
                                    }
                                }
                            }
                        }
                        HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.6f))
                    }
                }
            }

            // Main scrollable formatting toolbar
            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.5f))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                ToolbarIconKey(Icons.Outlined.Title, "#", "Heading (cycles #, ##, ###)", "fmt_heading") { onAction(FormatAction.HEADING) }
                ToolbarIconKey(Icons.Outlined.FormatBold, "**b**", "Bold (**text**)", "fmt_bold") { onAction(FormatAction.BOLD) }
                ToolbarIconKey(Icons.Outlined.FormatItalic, "*i*", "Italic (*text*)", "fmt_italic") { onAction(FormatAction.ITALIC) }
                ToolbarIconKey(Icons.Outlined.FormatStrikethrough, "~~s~~", "Strikethrough (~~text~~)", "fmt_strike") { onAction(FormatAction.STRIKE) }
                ToolbarTextKey("[[]]", "link", "Wiki link ([[note]])", "fmt_wiki_link", emphasized = true) { onAction(FormatAction.WIKI_LINK) }
                ToolbarIconKey(Icons.Outlined.Tag, "#tag", "Tag (#)", "fmt_tag") { onAction(FormatAction.TAG) }
                ToolbarIconKey(Icons.Outlined.CheckBox, "- [ ]", "Checklist (- [ ])", "fmt_checklist") { onAction(FormatAction.CHECKLIST) }
                ToolbarIconKey(Icons.AutoMirrored.Outlined.FormatListBulleted, "-", "Bullet list (- )", "fmt_bullet") { onAction(FormatAction.BULLET) }
                ToolbarIconKey(Icons.Outlined.FormatListNumbered, "1.", "Numbered list (1. )", "fmt_numbered") { onAction(FormatAction.NUMBERED) }
                ToolbarQuoteKey("Blockquote (> )", "fmt_quote") { onAction(FormatAction.QUOTE) }
                ToolbarIconKey(Icons.Outlined.Code, "`c`", "Inline code (`code`)", "fmt_code") { onAction(FormatAction.INLINE_CODE) }
                ToolbarIconKey(Icons.Outlined.DataObject, "```", "Code block (```)", "fmt_code_block") { onAction(FormatAction.CODE_BLOCK) }
                ToolbarIconKey(Icons.Outlined.Link, "[]()", "Web link ([text](url))", "fmt_link") { onAction(FormatAction.LINK) }
                if (onAddPhoto != null) {
                    ToolbarIconKey(Icons.Outlined.AddPhotoAlternate, "photo", "Attach photo", "fmt_photo", onAddPhoto)
                }
                ToolbarIconKey(Icons.Outlined.TableChart, "table", "Table", "fmt_table") { onAction(FormatAction.TABLE) }
                ToolbarIconKey(Icons.Outlined.HorizontalRule, "---", "Divider (---)", "fmt_divider") { onAction(FormatAction.DIVIDER) }
                ToolbarIconKey(Icons.AutoMirrored.Outlined.FormatIndentIncrease, "indent", "Indent line", "fmt_indent") { onAction(FormatAction.INDENT) }
            }
        }
    }
}

private fun slashIcon(kind: SlashCommandKind): ImageVector = when (kind) {
    SlashCommandKind.HEADING -> Icons.Outlined.Title
    SlashCommandKind.CHECKLIST -> Icons.Outlined.CheckBox
    SlashCommandKind.CODE -> Icons.Outlined.DataObject
    SlashCommandKind.TABLE -> Icons.Outlined.TableChart
    SlashCommandKind.QUOTE -> Icons.Outlined.FormatQuote
    SlashCommandKind.CALLOUT -> Icons.Outlined.Info
    SlashCommandKind.WIKI_LINK -> Icons.Outlined.Link
    SlashCommandKind.DATE -> Icons.Outlined.CalendarToday
    SlashCommandKind.DIVIDER -> Icons.Outlined.HorizontalRule
}

@Composable
private fun ToolbarIconKey(
    icon: ImageVector,
    syntaxHint: String,
    contentDesc: String,
    tag: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = androidx.compose.ui.graphics.Color.Transparent,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .semantics { contentDescription = contentDesc }
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .testTag(tag),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = syntaxHint,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Visible,
            )
        }
    }
}

@Composable
private fun ToolbarQuoteKey(
    contentDesc: String,
    tag: String,
    onClick: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = androidx.compose.ui.graphics.Color.Transparent,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .semantics { contentDescription = contentDesc }
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .testTag(tag),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier.height(18.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(2.5.dp)
                        .height(14.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(colorScheme.primary),
                )
                Text(
                    text = ">",
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        lineHeight = 16.sp,
                    ),
                    color = colorScheme.onSurface,
                    maxLines = 1,
                )
            }
            Text(
                text = "quote",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                ),
                color = colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun ToolbarTextKey(
    label: String,
    syntaxHint: String,
    contentDesc: String,
    tag: String,
    emphasized: Boolean = false,
    onClick: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (emphasized) colorScheme.primaryContainer.copy(alpha = 0.7f) else androidx.compose.ui.graphics.Color.Transparent,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .padding(horizontal = 2.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .semantics { contentDescription = contentDesc }
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .testTag(tag),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 18.sp,
                ),
                color = if (emphasized) colorScheme.onPrimaryContainer else colorScheme.onSurface,
                maxLines = 1,
                modifier = Modifier.height(18.dp),
            )
            Text(
                text = syntaxHint,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                ),
                color = if (emphasized) colorScheme.onPrimaryContainer.copy(alpha = 0.8f) else colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}
