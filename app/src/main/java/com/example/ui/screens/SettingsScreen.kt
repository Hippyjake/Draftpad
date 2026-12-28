package com.example.ui.screens

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.AppPreferences
import com.example.data.StarterWikiContent
import com.example.markdown.SyntaxHighlighter
import com.example.ui.theme.FrauncesFontFamily
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalSyntaxColors
import com.example.ui.theme.ThemeMode

@Composable
fun SettingsScreen(
    preferences: AppPreferences,
    onBack: () -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
    onFontSizeChange: (Int) -> Unit,
    onLineNumbersChange: (Boolean) -> Unit,
    onWordWrapChange: (Boolean) -> Unit,
    onAutoSaveChange: (Boolean) -> Unit,
    onIndentSpacesChange: (Int) -> Unit,
    onReadingStatsChange: (Boolean) -> Unit,
    onCodeLineNumbersChange: (Boolean) -> Unit,
    onDefaultCollectionChange: (String) -> Unit,
    onAutoUpdateLinksChange: (Boolean) -> Unit,
    noteCount: Int = 0,
    collectionCount: Int = 0,
    isBackupWorking: Boolean = false,
    backupProgressLabel: String = "",
    onBackupIncludeManifestChange: (Boolean) -> Unit = {},
    onBackupOrganizeByCollectionChange: (Boolean) -> Unit = {},
    onBackupIncludeTemplatesChange: (Boolean) -> Unit = {},
    onBackupIncludeAttachmentsChange: (Boolean) -> Unit = {},
    onExportVaultZip: () -> Unit = {},
    onShareVaultZip: () -> Unit = {},
    onRestoreVaultZip: () -> Unit = {},
    customTemplateCount: Int = 0,
    builtInTemplateCount: Int = StarterWikiContent.templates.size,
    attachmentCount: Int = 0,
    onOpenTemplates: () -> Unit = {},
    syncCardsContent: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)

    val colorScheme = MaterialTheme.colorScheme
    val syntax = LocalSyntaxColors.current
    val supportsDynamic = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 720.dp)
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("settings_back_button"),
            ) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.action_back),
                )
            }
            Text(
                text = "Settings",
                style = MaterialTheme.typography.headlineMedium,
                color = colorScheme.onSurface,
            )
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Live Mini Preview Card
            item {
                val sampleCode = remember(syntax) {
                    SyntaxHighlighter.highlightToAnnotatedString(
                        code = "val note = \"[[Draftpad]]\" // ready",
                        language = "kotlin",
                        syntax = syntax,
                    )
                }
                val sampleWiki = remember(syntax) {
                    buildAnnotatedString {
                        append("Link ideas with ")
                        pushStyle(
                            SpanStyle(
                                color = syntax.wikiLinkResolved,
                                background = syntax.wikiLinkResolvedBg,
                                fontWeight = FontWeight.SemiBold,
                            )
                        )
                        append(" Wiki Links ")
                        pop()
                        append(" and ")
                        pushStyle(SpanStyle(color = syntax.tagText, background = syntax.tagBg))
                        append(" #tags ")
                        pop()
                    }
                }
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = colorScheme.surface,
                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Live Appearance Preview",
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "Quiet focus, connected ideas",
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontFamily = FrauncesFontFamily,
                                color = colorScheme.primary,
                            ),
                        )
                        Text(
                            text = sampleWiki,
                            style = MaterialTheme.typography.bodyMedium.copy(color = colorScheme.onSurface),
                        )
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = syntax.codeBackground,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = sampleCode,
                                style = TextStyle(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = (preferences.editorFontSizeSp - 2).coerceAtLeast(11).sp,
                                    color = colorScheme.onSurface,
                                ),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            )
                        }
                    }
                }
            }

            // Appearance Section
            item {
                SettingsGroupCard(title = "Appearance") {
                    Text(
                        text = "Theme mode",
                        style = MaterialTheme.typography.labelLarge,
                        color = colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        ThemeMode.entries.forEachIndexed { idx, mode ->
                            SegmentedButton(
                                selected = preferences.themeMode == mode,
                                onClick = { onThemeModeChange(mode) },
                                shape = SegmentedButtonDefaults.itemShape(idx, ThemeMode.entries.size),
                                modifier = Modifier.testTag("theme_mode_${mode.name.lowercase()}"),
                            ) {
                                Text(mode.label)
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    SwitchRow(
                        title = "Dynamic color",
                        subtitle = if (supportsDynamic) "Adapt palette from your device wallpaper"
                        else "Requires Android 12 or newer (using Paper & Ink palette)",
                        checked = preferences.dynamicColor && supportsDynamic,
                        enabled = supportsDynamic,
                        onCheckedChange = onDynamicColorChange,
                        tag = "settings_dynamic_color_switch",
                    )
                }
            }

            // Editor Section
            item {
                SettingsGroupCard(title = "Editor") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Editor font size", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "${preferences.editorFontSizeSp} sp",
                            style = MaterialTheme.typography.labelLarge,
                            color = colorScheme.primary,
                        )
                    }
                    Slider(
                        value = preferences.editorFontSizeSp.toFloat(),
                        onValueChange = { onFontSizeChange(it.toInt()) },
                        valueRange = 12f..22f,
                        steps = 9,
                        modifier = Modifier.testTag("settings_font_size_slider"),
                    )
                    HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.5f))
                    SwitchRow(
                        title = "Line numbers",
                        subtitle = "Show line gutter in the Markdown editor",
                        checked = preferences.showLineNumbers,
                        onCheckedChange = onLineNumbersChange,
                        tag = "settings_line_numbers_switch",
                    )
                    SwitchRow(
                        title = "Soft word wrap",
                        subtitle = "Wrap long lines to fit screen width",
                        checked = preferences.wordWrap,
                        onCheckedChange = onWordWrapChange,
                        tag = "settings_word_wrap_switch",
                    )
                    SwitchRow(
                        title = "Auto-save",
                        subtitle = "Save edits automatically after typing pauses",
                        checked = preferences.autoSave,
                        onCheckedChange = onAutoSaveChange,
                        tag = "settings_autosave_switch",
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Indent width", style = MaterialTheme.typography.bodyLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(2, 4).forEach { sp ->
                                FilterChip(
                                    selected = preferences.indentSpaces == sp,
                                    onClick = { onIndentSpacesChange(sp) },
                                    label = { Text("$sp spaces") },
                                )
                            }
                        }
                    }
                }
            }

            // Preview & Wiki Section
            item {
                SettingsGroupCard(title = "Preview & Personal Wiki") {
                    SwitchRow(
                        title = "Reading time & link stats",
                        subtitle = "Show subtle footer bar in the editor",
                        checked = preferences.showReadingStats,
                        onCheckedChange = onReadingStatsChange,
                        tag = "settings_stats_switch",
                    )
                    SwitchRow(
                        title = "Code block line numbers",
                        subtitle = "Display line numbers in rendered code fences",
                        checked = preferences.showCodeLineNumbers,
                        onCheckedChange = onCodeLineNumbersChange,
                        tag = "settings_code_lines_switch",
                    )
                    SwitchRow(
                        title = "Update [[wiki links]] on rename",
                        subtitle = "Keep links valid when renaming notes",
                        checked = preferences.autoUpdateLinksOnRename,
                        onCheckedChange = onAutoUpdateLinksChange,
                        tag = "settings_rename_links_switch",
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Default collection for new notes",
                        style = MaterialTheme.typography.labelLarge,
                        color = colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        StarterWikiContent.defaultCollections.forEach { col ->
                            FilterChip(
                                selected = preferences.defaultCollection == col,
                                onClick = { onDefaultCollectionChange(col) },
                                label = { Text(col) },
                            )
                        }
                    }
                }
            }

            // Note Templates Section
            item {
                SettingsGroupCard(title = "Note Templates") {
                    Text(
                        text = "$customTemplateCount custom · $builtInTemplateCount built-in starters (incl. Work Trip Planner)",
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "Create reusable blueprints with {{date}}, {{weekday}}, and {{title}} placeholders.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = onOpenTemplates,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_manage_templates_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Manage Templates")
                    }
                }
            }

            if (syncCardsContent != null) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        syncCardsContent()
                    }
                }
            }

            // Backup & Vault Export Section
            item {
                val lastBackupLabel = remember(preferences.lastBackupAt) {
                    if (preferences.lastBackupAt <= 0L) "No backup yet"
                    else "Last backup: ${formatBackupTime(preferences.lastBackupAt)}"
                }
                SettingsGroupCard(title = "Backup & Vault Export") {
                    val backupSummary = buildList {
                        add("$noteCount ${if (noteCount == 1) "note" else "notes"}")
                        add("$collectionCount ${if (collectionCount == 1) "collection" else "collections"}")
                        if (customTemplateCount > 0) {
                            add("$customTemplateCount ${if (customTemplateCount == 1) "template" else "templates"}")
                        }
                        if (attachmentCount > 0) {
                            add("$attachmentCount ${if (attachmentCount == 1) "photo" else "photos"}")
                        }
                        add(lastBackupLabel)
                    }.joinToString(" · ")
                    Text(
                        text = backupSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                    )
                    if (preferences.lastRestoreAt > 0L) {
                        Text(
                            text = "Last restore: ${formatBackupTime(preferences.lastRestoreAt)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    SwitchRow(
                        title = "Organize by collection folders",
                        subtitle = "Store notes inside Inbox/, Journal/, Work/ subfolders",
                        checked = preferences.backupOrganizeByCollection,
                        enabled = !isBackupWorking,
                        onCheckedChange = onBackupOrganizeByCollectionChange,
                        tag = "settings_backup_folders_switch",
                    )
                    SwitchRow(
                        title = "Include custom templates",
                        subtitle = "Save reusable templates under _templates/ in the archive",
                        checked = preferences.backupIncludeTemplates,
                        enabled = !isBackupWorking,
                        onCheckedChange = onBackupIncludeTemplatesChange,
                        tag = "settings_backup_templates_switch",
                    )
                    SwitchRow(
                        title = "Include photo attachments",
                        subtitle = "Bundle attached field photos under _attachments/ for full restores",
                        checked = preferences.backupIncludeAttachments,
                        enabled = !isBackupWorking,
                        onCheckedChange = onBackupIncludeAttachmentsChange,
                        tag = "settings_backup_attachments_switch",
                    )
                    SwitchRow(
                        title = "Include metadata manifest",
                        subtitle = "Preserve pins, template details, and original dates",
                        checked = preferences.backupIncludeManifest,
                        enabled = !isBackupWorking,
                        onCheckedChange = onBackupIncludeManifestChange,
                        tag = "settings_backup_manifest_switch",
                    )
                    AnimatedVisibility(visible = isBackupWorking) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            if (backupProgressLabel.isNotBlank()) {
                                Text(
                                    text = backupProgressLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colorScheme.primary,
                                )
                            }
                        }
                    }
                    val hasAnythingToBackup = noteCount > 0 || customTemplateCount > 0 || attachmentCount > 0
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = onExportVaultZip,
                            enabled = !isBackupWorking && hasAnythingToBackup,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_export_vault_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Archive,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Export .zip")
                        }
                        OutlinedButton(
                            onClick = onShareVaultZip,
                            enabled = !isBackupWorking && hasAnythingToBackup,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_share_vault_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Share,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Share")
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    OutlinedButton(
                        onClick = onRestoreVaultZip,
                        enabled = !isBackupWorking,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_restore_vault_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Restore,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Restore from Backup (.zip)")
                    }
                }
            }

            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun SettingsGroupCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(bottom = 6.dp),
            )
            content()
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String,
    enabled: Boolean = true,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (enabled) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag),
        )
    }
}

private fun formatBackupTime(epochMs: Long): String =
    SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date(epochMs))
