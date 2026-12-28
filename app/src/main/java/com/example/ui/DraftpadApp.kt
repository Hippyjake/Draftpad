package com.example.ui

import android.app.Activity
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.PostAdd
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SettingsBrightness
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.WrapText
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.data.AppContainer
import com.example.data.NoteWithStats
import com.example.data.StarterWikiContent
import com.example.markdown.ExportFormat
import com.example.data.VaultBackupCodec
import com.example.ui.components.CloudBackupSettingsCard
import com.example.ui.components.ImportModeDialog
import com.example.ui.components.LibrarySyncStatusButton
import com.example.ui.components.MoveCollectionDialog
import com.example.ui.components.PaletteCommand
import com.example.ui.components.PaletteMode
import com.example.ui.components.QuickSwitcherOverlay
import com.example.ui.components.QuickSyncSheet
import com.example.ui.components.RenameNoteDialog
import com.example.ui.components.RestoreBackupDialog
import com.example.ui.components.SyncthingSettingsCard
import com.example.ui.components.TemplateEditorDialog
import com.example.ui.components.TemplatePickerSheet
import com.example.sync.onGoogleSignInClicked
import com.example.sync.signOutGoogle
import com.example.ui.navigation.AppScreen
import com.example.ui.navigation.HomeTab
import com.example.ui.screens.EditorScreen
import com.example.ui.screens.GraphScreen
import com.example.ui.screens.IndexScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TasksScreen
import com.example.ui.screens.TemplatesScreen
import com.example.ui.theme.DraftpadTheme
import com.example.ui.theme.ThemeMode
import com.example.viewmodel.BackupViewModel
import com.example.viewmodel.EditorViewModel
import com.example.viewmodel.FormatAction
import com.example.viewmodel.LibraryFilter
import com.example.viewmodel.LibraryViewModel
import com.example.viewmodel.SearchViewModel
import com.example.viewmodel.SettingsViewModel
import com.example.viewmodel.SyncViewModel
import com.example.viewmodel.TasksViewModel
import com.example.viewmodel.TemplatesViewModel
import kotlinx.coroutines.launch

@Composable
fun DraftpadApp(container: AppContainer) {
    val settingsVm: SettingsViewModel = viewModel(factory = SettingsViewModel.factory(container.preferencesRepository))
    val libraryVm: LibraryViewModel = viewModel(factory = LibraryViewModel.factory(container.knowledgeRepository))
    val editorVm: EditorViewModel = viewModel(
        factory = EditorViewModel.factory(container.knowledgeRepository, container.preferencesRepository),
    )
    val searchVm: SearchViewModel = viewModel(
        factory = SearchViewModel.factory(container.knowledgeRepository, container.preferencesRepository),
    )
    val backupVm: BackupViewModel = viewModel(
        factory = BackupViewModel.factory(
            container.knowledgeRepository,
            container.exportManager,
            container.preferencesRepository,
            container.attachmentStore,
        ),
    )
    val templatesVm: TemplatesViewModel = viewModel(
        factory = TemplatesViewModel.factory(container.knowledgeRepository),
    )
    val tasksVm: TasksViewModel = viewModel(
        factory = TasksViewModel.factory(container.knowledgeRepository),
    )
    val syncVm: SyncViewModel = viewModel(
        factory = SyncViewModel.factory(container.preferencesRepository, container.syncCoordinator),
    )

    val preferences by settingsVm.preferences.collectAsStateWithLifecycle()
    val libraryState by libraryVm.uiState.collectAsStateWithLifecycle()
    val editorState by editorVm.uiState.collectAsStateWithLifecycle()
    val searchState by searchVm.uiState.collectAsStateWithLifecycle()
    val backupState by backupVm.uiState.collectAsStateWithLifecycle()
    val templatesState by templatesVm.uiState.collectAsStateWithLifecycle()
    val tasksState by tasksVm.uiState.collectAsStateWithLifecycle()
    val cloudAuthState by syncVm.authState.collectAsStateWithLifecycle()
    val cloudSyncState by syncVm.cloudState.collectAsStateWithLifecycle()
    val syncthingSyncState by syncVm.syncthingState.collectAsStateWithLifecycle()
    val syncStatusMessage by syncVm.statusMessage.collectAsStateWithLifecycle()
    val attachmentStoreVersion by container.attachmentStore.version.collectAsStateWithLifecycle()
    var attachmentCount by remember { mutableStateOf(0) }
    LaunchedEffect(attachmentStoreVersion) {
        attachmentCount = container.attachmentStore.countAttachments()
    }

    val isDarkResolved = when (preferences.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    DraftpadTheme(
        themeMode = preferences.themeMode,
        dynamicColor = preferences.dynamicColor,
    ) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val snackbarHostState = remember { SnackbarHostState() }

        val appScreenSaver = remember {
            Saver<AppScreen, List<String>>(
                save = { screen ->
                    when (screen) {
                        is AppScreen.Home -> listOf("HOME", screen.tab.name)
                        is AppScreen.Editor -> listOf("EDITOR", screen.noteId)
                        AppScreen.Settings -> listOf("SETTINGS")
                        AppScreen.Templates -> listOf("TEMPLATES")
                    }
                },
                restore = { saved ->
                    when (saved.firstOrNull()) {
                        "EDITOR" -> saved.getOrNull(1)?.let { AppScreen.Editor(it) } ?: AppScreen.Home(HomeTab.NOTES)
                        "SETTINGS" -> AppScreen.Settings
                        "TEMPLATES" -> AppScreen.Templates
                        "HOME" -> {
                            val tab = saved.getOrNull(1)?.let { name ->
                                HomeTab.entries.firstOrNull { it.name == name }
                            } ?: HomeTab.NOTES
                            AppScreen.Home(tab)
                        }
                        else -> AppScreen.Home(HomeTab.NOTES)
                    }
                },
            )
        }

        var currentScreen by rememberSaveable(stateSaver = appScreenSaver) {
            mutableStateOf<AppScreen>(AppScreen.Home(HomeTab.NOTES))
        }
        var showTemplateSheet by rememberSaveable { mutableStateOf(false) }
        var pendingImportUri by remember { mutableStateOf<Uri?>(null) }
        var noteToRename by remember { mutableStateOf<NoteWithStats?>(null) }
        var noteToMove by remember { mutableStateOf<NoteWithStats?>(null) }
        var paletteVisible by remember { mutableStateOf(false) }
        var paletteInitialMode by remember { mutableStateOf(PaletteMode.NOTES) }
        var editorExportTrigger by remember { mutableStateOf(false) }
        var editorOutlineTrigger by remember { mutableStateOf(false) }
        var editorMoveTrigger by remember { mutableStateOf(false) }
        var isWideWindow by remember { mutableStateOf(false) }
        var showQuickSyncSheet by remember { mutableStateOf(false) }
        val credentialManager = remember(context) { CredentialManager.create(context) }
        val lifecycleOwner = LocalLifecycleOwner.current

        androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    syncVm.triggerSyncOnAppOpen()
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }

        var pendingExportContent by remember { mutableStateOf<String?>(null) }

        val openDocumentLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocument(),
        ) { uri ->
            if (uri != null) pendingImportUri = uri
        }

        val relinkDocumentLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocument(),
        ) { uri ->
            if (uri != null) editorVm.relinkExternalFile(uri)
        }

        val saveHtmlLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.CreateDocument("text/html"),
        ) { uri ->
            val content = pendingExportContent
            pendingExportContent = null
            if (uri != null && content != null) {
                scope.launch {
                    val ok = container.exportManager.writeToUri(uri, content)
                    snackbarHostState.showSnackbar(if (ok) "Exported HTML file" else "Export failed")
                }
            }
        }

        val saveMarkdownLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.CreateDocument("text/markdown"),
        ) { uri ->
            val content = pendingExportContent
            pendingExportContent = null
            if (uri != null && content != null) {
                scope.launch {
                    val ok = container.exportManager.writeToUri(uri, content)
                    snackbarHostState.showSnackbar(if (ok) "Saved Markdown copy" else "Save failed")
                }
            }
        }

        val exportVaultLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.CreateDocument("application/zip"),
        ) { uri ->
            if (uri != null) backupVm.exportVaultToUri(uri)
        }

        val restoreVaultLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocument(),
        ) { uri ->
            if (uri != null) backupVm.inspectBackupArchive(uri)
        }

        val syncthingFolderLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocumentTree(),
        ) { uri ->
            if (uri != null) syncVm.onSyncthingFolderPicked(uri)
        }

        LaunchedEffect(editorState.statusMessage) {
            val msg = editorState.statusMessage ?: return@LaunchedEffect
            snackbarHostState.showSnackbar(msg)
            editorVm.clearStatusMessage()
        }

        LaunchedEffect(backupState.statusMessage) {
            val msg = backupState.statusMessage ?: return@LaunchedEffect
            snackbarHostState.showSnackbar(msg)
            backupVm.clearStatusMessage()
        }

        LaunchedEffect(templatesState.statusMessage) {
            val msg = templatesState.statusMessage ?: return@LaunchedEffect
            snackbarHostState.showSnackbar(msg)
            templatesVm.clearStatusMessage()
        }

        LaunchedEffect(syncStatusMessage) {
            val msg = syncStatusMessage ?: return@LaunchedEffect
            snackbarHostState.showSnackbar(msg)
            syncVm.clearStatusMessage()
        }

        // Restore open note after process recreation if ViewModel lost its state
        LaunchedEffect(currentScreen) {
            val s = currentScreen
            if (s is AppScreen.Editor && editorState.note?.id != s.noteId && !editorState.isLoading) {
                editorVm.openNote(s.noteId, pushToBackStack = false)
            }
        }

        val openNote: (String) -> Unit = { noteId ->
            if (currentScreen is AppScreen.Editor) {
                editorVm.flushSaveNow()
            }
            editorVm.openNote(noteId, pushToBackStack = false)
            currentScreen = AppScreen.Editor(noteId)
        }

        val openNoteWithMatch: (String, String, Int) -> Unit = { noteId, matchQuery, lineIndex ->
            if (currentScreen is AppScreen.Editor) {
                editorVm.flushSaveNow()
            }
            editorVm.openNote(
                noteId = noteId,
                pushToBackStack = false,
                initialSearchQuery = matchQuery.ifBlank { null },
                initialScrollLine = if (matchQuery.isNotBlank()) lineIndex else null,
            )
            currentScreen = AppScreen.Editor(noteId)
        }

        val openNoteAtLine: (String, Int?) -> Unit = { noteId, lineIndex ->
            if (currentScreen is AppScreen.Editor) {
                editorVm.flushSaveNow()
            }
            editorVm.openNote(
                noteId = noteId,
                pushToBackStack = false,
                initialScrollLine = lineIndex,
            )
            currentScreen = AppScreen.Editor(noteId)
        }

        val openQuickSwitcher: (PaletteMode) -> Unit = { mode ->
            paletteInitialMode = mode
            paletteVisible = true
        }

        val isInEditor = currentScreen is AppScreen.Editor

        val commands = remember(
            isInEditor,
            isWideWindow,
            preferences.showLineNumbers,
            preferences.wordWrap,
            preferences.dynamicColor,
            editorState.isFocusMode,
            editorState.title,
            editorState.note?.collection,
            editorState.fieldValue.text,
            templatesState.allTemplates,
        ) {
            buildList {
                // Navigation
                add(PaletteCommand("nav_notes", "Navigate", "Notes Library", Icons.Outlined.Description, keywords = "home list") {
                    if (isInEditor) editorVm.flushSaveNow()
                    currentScreen = AppScreen.Home(HomeTab.NOTES)
                })
                add(PaletteCommand("nav_search", "Navigate", "Full-Text Search", Icons.Outlined.Search, shortcut = "⇧⌘F", keywords = "find body content") {
                    if (isInEditor) editorVm.flushSaveNow()
                    currentScreen = AppScreen.Home(HomeTab.SEARCH)
                })
                add(PaletteCommand("nav_tasks", "Navigate", "Tasks & Checklists", Icons.Outlined.TaskAlt, keywords = "todo checklist action items") {
                    if (isInEditor) editorVm.flushSaveNow()
                    currentScreen = AppScreen.Home(HomeTab.TASKS)
                })
                add(PaletteCommand("nav_index", "Navigate", "Wiki Index (Collections & Tags)", Icons.Outlined.FolderCopy, keywords = "folders tags") {
                    if (isInEditor) editorVm.flushSaveNow()
                    currentScreen = AppScreen.Home(HomeTab.INDEX)
                })
                add(PaletteCommand("nav_graph", "Navigate", "Knowledge Graph", Icons.Outlined.Hub, keywords = "network links") {
                    if (isInEditor) editorVm.flushSaveNow()
                    currentScreen = AppScreen.Home(HomeTab.GRAPH)
                })
                add(PaletteCommand("nav_daily", "Navigate", "Open Today's Daily Note", Icons.Outlined.CalendarToday, keywords = "journal today") {
                    libraryVm.openOrCreateDailyNote(openNote)
                })
                add(PaletteCommand("nav_templates", "Navigate", "Manage Note Templates", Icons.Outlined.AutoAwesome, keywords = "template blueprint custom travel") {
                    if (isInEditor) editorVm.flushSaveNow()
                    currentScreen = AppScreen.Templates
                })
                add(PaletteCommand("nav_settings", "Navigate", "Settings & Appearance", Icons.Outlined.Settings, keywords = "theme prefs") {
                    if (isInEditor) editorVm.flushSaveNow()
                    currentScreen = AppScreen.Settings
                })

                // Create
                add(PaletteCommand("new_blank", "Create", "New Blank Note", Icons.Outlined.NoteAdd, shortcut = "⌘N", keywords = "create") {
                    libraryVm.createNote(StarterWikiContent.templates.first(), preferences.defaultCollection, openNote)
                })
                templatesState.allTemplates
                    .filterNot { it.isBuiltIn && it.id == "blank" }
                    .forEach { tpl ->
                        add(
                            PaletteCommand(
                                id = "tpl_${if (tpl.isBuiltIn) "builtin" else "custom"}_${tpl.id}",
                                group = if (tpl.isBuiltIn) "Create" else "My Templates",
                                label = "New ${tpl.name}",
                                icon = if (tpl.isBuiltIn) Icons.Outlined.Description else Icons.Outlined.AutoAwesome,
                                keywords = "template ${tpl.collection} ${tpl.description}",
                            ) {
                                libraryVm.createNote(tpl, preferences.defaultCollection, openNote)
                            },
                        )
                    }
                add(PaletteCommand("import_md", "Create", "Import .md File from Device", Icons.Outlined.FileOpen, keywords = "open saf file") {
                    openDocumentLauncher.launch(arrayOf("text/markdown", "text/plain", "application/octet-stream", "*/*"))
                })
                add(PaletteCommand("vault_export", "Backup", "Export Vault Backup (.zip)", Icons.Outlined.Archive, keywords = "backup archive zip export all") {
                    if (isInEditor) editorVm.flushSaveNow()
                    exportVaultLauncher.launch(VaultBackupCodec.defaultBackupFileName())
                })
                add(PaletteCommand("vault_restore", "Backup", "Restore Vault Backup (.zip)", Icons.Outlined.Restore, keywords = "backup archive zip import restore") {
                    if (isInEditor) editorVm.flushSaveNow()
                    restoreVaultLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream", "*/*"))
                })

                // Context-aware Editor Actions
                if (isInEditor) {
                    add(PaletteCommand("ed_cycle_mode", "Editor", "Cycle Edit / Split / Preview", Icons.Outlined.Edit, shortcut = "⌘E", keywords = "view preview") {
                        editorVm.cycleViewMode(isWideWindow)
                    })
                    add(PaletteCommand("ed_focus", "Editor", if (editorState.isFocusMode) "Exit Focus Mode" else "Enter Focus Mode", Icons.Outlined.Fullscreen, keywords = "zen distraction") {
                        editorVm.toggleFocusMode()
                    })
                    add(PaletteCommand("ed_find", "Editor", "Find & Replace", Icons.Outlined.Search, shortcut = "⌘F", keywords = "search") {
                        editorVm.toggleFindBar()
                    })
                    add(PaletteCommand("ed_outline", "Editor", "Outline & Backlinks", Icons.Outlined.FormatListBulleted, keywords = "headings connections") {
                        editorOutlineTrigger = true
                    })
                    add(PaletteCommand("ed_save", "Editor", "Save Note Now", Icons.Outlined.Save, shortcut = "⌘S") {
                        editorVm.flushSaveNow()
                        editorVm.showStatus("Saved")
                    })
                    add(PaletteCommand("ed_save_template", "Editor", "Save Note as Template", Icons.Outlined.PostAdd, keywords = "reusable blueprint") {
                        templatesVm.openSaveNoteAsTemplate(
                            noteTitle = editorState.title,
                            noteCollection = editorState.note?.collection ?: preferences.defaultCollection,
                            noteContent = editorState.fieldValue.text,
                        )
                    })
                    add(PaletteCommand("ed_wiki", "Editor", "Insert [[Wiki Link]]", Icons.Outlined.Link) {
                        editorVm.applyFormatting(FormatAction.WIKI_LINK)
                    })
                    add(PaletteCommand("ed_code", "Editor", "Insert Code Block", Icons.Outlined.Code) {
                        editorVm.applyFormatting(FormatAction.CODE_BLOCK)
                    })
                    add(PaletteCommand("ed_table", "Editor", "Insert Table", Icons.Outlined.TableChart) {
                        editorVm.applyFormatting(FormatAction.TABLE)
                    })
                    add(PaletteCommand("ed_date", "Editor", "Insert Today's Date", Icons.Outlined.CalendarToday) {
                        editorVm.insertTodayDate()
                    })
                    add(PaletteCommand("ed_move", "Editor", "Move to Collection", Icons.Outlined.DriveFileMove, keywords = "folder") {
                        editorMoveTrigger = true
                    })
                    add(PaletteCommand("ed_lines", "Editor", if (preferences.showLineNumbers) "Hide Line Numbers" else "Show Line Numbers", Icons.Outlined.FormatListNumbered) {
                        settingsVm.setShowLineNumbers(!preferences.showLineNumbers)
                    })
                    add(PaletteCommand("ed_wrap", "Editor", if (preferences.wordWrap) "Disable Word Wrap" else "Enable Word Wrap", Icons.Outlined.WrapText) {
                        settingsVm.setWordWrap(!preferences.wordWrap)
                    })

                    // Export
                    add(PaletteCommand("exp_dialog", "Export", "Export HTML / PDF / Markdown…", Icons.Outlined.FileDownload) {
                        editorExportTrigger = true
                    })
                    add(PaletteCommand("exp_pdf", "Export", "Print / Save as PDF", Icons.Outlined.PictureAsPdf) {
                        val activity = context as? Activity
                        if (activity != null) {
                            val html = editorVm.buildExportHtml(isDarkResolved)
                            container.exportManager.printHtmlAsPdf(
                                activity = activity,
                                jobTitle = editorState.title.ifBlank { "Draftpad" },
                                html = html,
                                onError = { editorVm.showStatus(it) },
                            )
                        }
                    })
                    add(PaletteCommand("exp_html", "Export", "Save HTML File", Icons.Outlined.FileDownload) {
                        val safeName = container.exportManager.sanitizeExportFileName(editorState.title)
                        pendingExportContent = editorVm.buildExportHtml(isDarkResolved)
                        saveHtmlLauncher.launch("$safeName.html")
                    })
                }

                // Theme
                add(PaletteCommand("theme_system", "Theme", "Theme: System (Auto)", Icons.Outlined.SettingsBrightness) {
                    settingsVm.setThemeMode(ThemeMode.SYSTEM)
                })
                add(PaletteCommand("theme_light", "Theme", "Theme: Light Paper", Icons.Outlined.LightMode) {
                    settingsVm.setThemeMode(ThemeMode.LIGHT)
                })
                add(PaletteCommand("theme_dark", "Theme", "Theme: Dark Studio", Icons.Outlined.DarkMode) {
                    settingsVm.setThemeMode(ThemeMode.DARK)
                })
                add(PaletteCommand("theme_dynamic", "Theme", if (preferences.dynamicColor) "Disable Dynamic Color" else "Enable Dynamic Color", Icons.Outlined.Palette) {
                    settingsVm.setDynamicColor(!preferences.dynamicColor)
                })
            }
        }

        // Hardware keyboard shortcuts (tablets, foldables, Chromebooks, Bluetooth keyboards)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    val mod = event.isCtrlPressed || event.isMetaPressed
                    if (!mod) return@onPreviewKeyEvent false
                    when (event.key) {
                        Key.K, Key.P -> {
                            openQuickSwitcher(PaletteMode.NOTES)
                            true
                        }
                        Key.N -> {
                            libraryVm.createNote(StarterWikiContent.templates.first(), preferences.defaultCollection, openNote)
                            true
                        }
                        Key.S -> if (isInEditor) {
                            editorVm.flushSaveNow()
                            editorVm.showStatus("Saved")
                            true
                        } else false
                        Key.F -> if (event.isShiftPressed) {
                            if (isInEditor) editorVm.flushSaveNow()
                            currentScreen = AppScreen.Home(HomeTab.SEARCH)
                            true
                        } else if (isInEditor) {
                            editorVm.toggleFindBar()
                            true
                        } else {
                            currentScreen = AppScreen.Home(HomeTab.SEARCH)
                            true
                        }
                        Key.B -> if (isInEditor) {
                            editorVm.applyFormatting(FormatAction.BOLD)
                            true
                        } else false
                        Key.I -> if (isInEditor) {
                            editorVm.applyFormatting(FormatAction.ITALIC)
                            true
                        } else false
                        Key.E -> if (isInEditor) {
                            editorVm.cycleViewMode(isWideWindow)
                            true
                        } else false
                        else -> false
                    }
                },
        ) {
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                snackbarHost = { SnackbarHost(snackbarHostState) },
            ) { _ ->
                // Directional slide + fade screen transitions
                AnimatedContent(
                    targetState = currentScreen,
                    transitionSpec = {
                        val enteringDetail = targetState !is AppScreen.Home && initialState is AppScreen.Home
                        val exitingDetail = targetState is AppScreen.Home && initialState !is AppScreen.Home
                        when {
                            enteringDetail -> (
                                slideInHorizontally(tween(240)) { it / 4 } + fadeIn(tween(200))
                                ) togetherWith (
                                slideOutHorizontally(tween(220)) { -it / 6 } + fadeOut(tween(160))
                                )
                            exitingDetail -> (
                                slideInHorizontally(tween(240)) { -it / 6 } + fadeIn(tween(200))
                                ) togetherWith (
                                slideOutHorizontally(tween(220)) { it / 4 } + fadeOut(tween(160))
                                )
                            else -> fadeIn(tween(180)) togetherWith fadeOut(tween(150))
                        }
                    },
                    label = "root_screen_switch",
                ) { screen ->
                    when (screen) {
                        is AppScreen.Home -> {
                            BoxWithConstraints(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(MaterialTheme.colorScheme.background),
                            ) {
                                val useRail = maxWidth >= 680.dp
                                isWideWindow = maxWidth >= 720.dp

                                if (useRail) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .statusBarsPadding()
                                            .navigationBarsPadding(),
                                    ) {
                                        NavigationRail(
                                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                            header = {
                                                FloatingActionButton(
                                                    onClick = { showTemplateSheet = true },
                                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier
                                                        .padding(top = 8.dp)
                                                        .testTag("new_note_fab"),
                                                ) {
                                                    Icon(
                                                        Icons.Rounded.Add,
                                                        contentDescription = stringResource(R.string.action_new_note),
                                                    )
                                                }
                                            },
                                        ) {
                                            Spacer(Modifier.padding(top = 12.dp))
                                            HomeTab.entries.forEach { tab ->
                                                val selected = screen.tab == tab
                                                NavigationRailItem(
                                                    selected = selected,
                                                    onClick = { currentScreen = AppScreen.Home(tab) },
                                                    icon = {
                                                        Icon(
                                                            imageVector = tabIcon(tab, selected),
                                                            contentDescription = tab.label,
                                                        )
                                                    },
                                                    label = { Text(tab.label) },
                                                    modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}"),
                                                )
                                            }
                                        }
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxHeight(),
                                            contentAlignment = Alignment.TopCenter,
                                        ) {
                                            HomeTabContent(
                                                tab = screen.tab,
                                                state = libraryState,
                                                searchState = searchState,
                                                tasksState = tasksState,
                                                libraryVm = libraryVm,
                                                searchVm = searchVm,
                                                tasksVm = tasksVm,
                                                onSwitchTab = { currentScreen = AppScreen.Home(it) },
                                                onOpenNote = openNote,
                                                onOpenNoteAtLine = openNoteAtLine,
                                                onOpenNoteWithMatch = openNoteWithMatch,
                                                onOpenQuickSwitcher = { openQuickSwitcher(PaletteMode.NOTES) },
                                                onImportFile = {
                                                    openDocumentLauncher.launch(
                                                        arrayOf("text/markdown", "text/plain", "application/octet-stream", "*/*"),
                                                    )
                                                },
                                                onOpenSettings = { currentScreen = AppScreen.Settings },
                                                onRequestRename = { noteToRename = it },
                                                onRequestMove = { noteToMove = it },
                                                onRequestCreate = { showTemplateSheet = true },
                                                syncStatusButton = if (cloudAuthState.isSignedIn || preferences.syncthingTreeUri.isNotBlank()) {
                                                    {
                                                        LibrarySyncStatusButton(
                                                            cloudState = cloudSyncState,
                                                            syncthingState = syncthingSyncState,
                                                            onClick = { showQuickSyncSheet = true },
                                                        )
                                                    }
                                                } else null,
                                                onDeleteNote = { noteId ->
                                                    libraryVm.deleteNote(noteId) { title ->
                                                        scope.launch {
                                                            val res = snackbarHostState.showSnackbar(
                                                                message = "Deleted \"$title\"",
                                                                actionLabel = "Undo",
                                                                duration = SnackbarDuration.Short,
                                                            )
                                                            if (res == SnackbarResult.ActionPerformed) {
                                                                libraryVm.undoDelete()
                                                            } else {
                                                                libraryVm.clearRecentlyDeleted()
                                                            }
                                                        }
                                                    }
                                                },
                                            )
                                        }
                                    }
                                } else {
                                    Scaffold(
                                        containerColor = MaterialTheme.colorScheme.background,
                                        floatingActionButton = {
                                            if (screen.tab == HomeTab.NOTES) {
                                                FloatingActionButton(
                                                    onClick = { showTemplateSheet = true },
                                                    containerColor = MaterialTheme.colorScheme.primary,
                                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                                    modifier = Modifier.testTag("new_note_fab"),
                                                ) {
                                                    Icon(
                                                        Icons.Rounded.Add,
                                                        contentDescription = stringResource(R.string.action_new_note),
                                                    )
                                                }
                                            }
                                        },
                                        bottomBar = {
                                            NavigationBar(
                                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                            ) {
                                                HomeTab.entries.forEach { tab ->
                                                    val selected = screen.tab == tab
                                                    NavigationBarItem(
                                                        selected = selected,
                                                        onClick = { currentScreen = AppScreen.Home(tab) },
                                                        icon = {
                                                            Icon(
                                                                imageVector = tabIcon(tab, selected),
                                                                contentDescription = tab.label,
                                                            )
                                                        },
                                                        label = { Text(tab.label) },
                                                        modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}"),
                                                    )
                                                }
                                            }
                                        },
                                    ) { innerPadding ->
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(innerPadding),
                                            contentAlignment = Alignment.TopCenter,
                                        ) {
                                            HomeTabContent(
                                                tab = screen.tab,
                                                state = libraryState,
                                                searchState = searchState,
                                                tasksState = tasksState,
                                                libraryVm = libraryVm,
                                                searchVm = searchVm,
                                                tasksVm = tasksVm,
                                                onSwitchTab = { currentScreen = AppScreen.Home(it) },
                                                onOpenNote = openNote,
                                                onOpenNoteAtLine = openNoteAtLine,
                                                onOpenNoteWithMatch = openNoteWithMatch,
                                                onOpenQuickSwitcher = { openQuickSwitcher(PaletteMode.NOTES) },
                                                onImportFile = {
                                                    openDocumentLauncher.launch(
                                                        arrayOf("text/markdown", "text/plain", "application/octet-stream", "*/*"),
                                                    )
                                                },
                                                onOpenSettings = { currentScreen = AppScreen.Settings },
                                                onRequestRename = { noteToRename = it },
                                                onRequestMove = { noteToMove = it },
                                                onRequestCreate = { showTemplateSheet = true },
                                                syncStatusButton = if (cloudAuthState.isSignedIn || preferences.syncthingTreeUri.isNotBlank()) {
                                                    {
                                                        LibrarySyncStatusButton(
                                                            cloudState = cloudSyncState,
                                                            syncthingState = syncthingSyncState,
                                                            onClick = { showQuickSyncSheet = true },
                                                        )
                                                    }
                                                } else null,
                                                onDeleteNote = { noteId ->
                                                    libraryVm.deleteNote(noteId) { title ->
                                                        scope.launch {
                                                            val res = snackbarHostState.showSnackbar(
                                                                message = "Deleted \"$title\"",
                                                                actionLabel = "Undo",
                                                                duration = SnackbarDuration.Short,
                                                            )
                                                            if (res == SnackbarResult.ActionPerformed) {
                                                                libraryVm.undoDelete()
                                                            } else {
                                                                libraryVm.clearRecentlyDeleted()
                                                            }
                                                        }
                                                    }
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        is AppScreen.Editor -> {
                            EditorScreen(
                                state = editorState,
                                preferences = preferences,
                                collections = libraryState.collections.keys.toList(),
                                onBack = {
                                    editorVm.navigateBackInWikiOrExit {
                                        currentScreen = AppScreen.Home(HomeTab.NOTES)
                                    }
                                },
                                onTitleChange = editorVm::onTitleChanged,
                                onContentChange = editorVm::onContentChanged,
                                onModeChange = editorVm::setViewMode,
                                onUndo = editorVm::undo,
                                onRedo = editorVm::redo,
                                onSaveNow = {
                                    editorVm.flushSaveNow()
                                    editorVm.showStatus("Saved")
                                },
                                onFormatAction = { action ->
                                    editorVm.applyFormatting(action, preferences.indentSpaces)
                                },
                                onSelectAutocomplete = editorVm::insertWikiAutocomplete,
                                onSelectSlashCommand = editorVm::insertSlashCommand,
                                onInsertTodayDate = editorVm::insertTodayDate,
                                onToggleFocusMode = editorVm::toggleFocusMode,
                                onOpenQuickSwitcher = { openQuickSwitcher(PaletteMode.NOTES) },
                                onJumpBreadcrumb = editorVm::jumpToBreadcrumb,
                                onToggleTask = editorVm::toggleTaskCheckbox,
                                onWikiLinkClick = editorVm::handleWikiLinkTap,
                                onConfirmCreateWiki = editorVm::confirmCreateUnresolvedWikiNote,
                                onDismissCreateWiki = editorVm::dismissCreateUnresolvedWikiNote,
                                onTagClick = { tag ->
                                    editorVm.flushSaveNow()
                                    libraryVm.clearAllFilters()
                                    libraryVm.selectTag(tag)
                                    currentScreen = AppScreen.Home(HomeTab.NOTES)
                                },
                                onOpenNoteById = { targetId ->
                                    editorVm.openNote(targetId, pushToBackStack = true)
                                },
                                onConvertMention = editorVm::convertUnlinkedMention,
                                onToggleFind = editorVm::toggleFindBar,
                                onFindQueryChange = editorVm::onFindQueryChange,
                                onReplaceQueryChange = editorVm::onReplaceQueryChange,
                                onFindPrev = editorVm::jumpToPrevMatch,
                                onFindNext = editorVm::jumpToNextMatch,
                                onReplaceCurrent = editorVm::replaceCurrentMatch,
                                onReplaceAll = editorVm::replaceAllMatches,
                                onJumpToLine = editorVm::jumpToLine,
                                onScrollFractionChange = editorVm::updateScrollFraction,
                                onClearScrollRequest = editorVm::clearScrollRequest,
                                onUpdateExportOptions = editorVm::updateExportOptions,
                                onExportSaveFile = {
                                    val fmt = editorState.exportOptions.format
                                    val safeName = container.exportManager.sanitizeExportFileName(editorState.title)
                                    if (fmt == ExportFormat.HTML) {
                                        pendingExportContent = editorVm.buildExportHtml(isDarkResolved)
                                        saveHtmlLauncher.launch("$safeName.html")
                                    } else {
                                        pendingExportContent = editorState.fieldValue.text
                                        saveMarkdownLauncher.launch("$safeName.md")
                                    }
                                },
                                onExportPrintPdf = {
                                    val activity = context as? Activity
                                    if (activity == null) {
                                        editorVm.showStatus("Unable to open print preview.")
                                    } else {
                                        val html = editorVm.buildExportHtml(isDarkResolved)
                                        container.exportManager.printHtmlAsPdf(
                                            activity = activity,
                                            jobTitle = editorState.title.ifBlank { "Draftpad" },
                                            html = html,
                                            onError = { err -> editorVm.showStatus(err) },
                                        )
                                    }
                                },
                                onExportShare = {
                                    val fmt = editorState.exportOptions.format
                                    val safeName = container.exportManager.sanitizeExportFileName(editorState.title)
                                    scope.launch {
                                        val ok = if (fmt == ExportFormat.HTML) {
                                            val html = editorVm.buildExportHtml(isDarkResolved)
                                            container.exportManager.shareTextFile("$safeName.html", "text/html", html)
                                        } else {
                                            container.exportManager.shareTextFile(
                                                "$safeName.md",
                                                "text/markdown",
                                                editorState.fieldValue.text,
                                            )
                                        }
                                        if (!ok) {
                                            snackbarHostState.showSnackbar("Unable to share file")
                                        }
                                    }
                                },
                                onSaveCopyToDevice = {
                                    val safeName = container.exportManager.sanitizeExportFileName(editorState.title)
                                    pendingExportContent = editorState.fieldValue.text
                                    saveMarkdownLauncher.launch("$safeName.md")
                                },
                                onMoveCollection = editorVm::moveActiveNoteToCollection,
                                onDetachToInternal = editorVm::detachExternalFileToLocal,
                                onRelinkExternal = {
                                    relinkDocumentLauncher.launch(
                                        arrayOf("text/markdown", "text/plain", "*/*"),
                                    )
                                },
                                onCopiedCode = {
                                    scope.launch { snackbarHostState.showSnackbar("Code copied") }
                                },
                                onSaveAsTemplate = {
                                    templatesVm.openSaveNoteAsTemplate(
                                        noteTitle = editorState.title,
                                        noteCollection = editorState.note?.collection ?: preferences.defaultCollection,
                                        noteContent = editorState.fieldValue.text,
                                    )
                                },
                                attachmentStore = container.attachmentStore,
                                onAttachPhoto = { fileName ->
                                    editorVm.insertAttachmentMarkdown(fileName)
                                },
                                onRemovePhoto = { fileName ->
                                    editorVm.removeAttachmentFromNote(fileName, container.attachmentStore)
                                },
                                onPhotoError = { msg -> editorVm.showStatus(msg) },
                                showExportExternalTrigger = editorExportTrigger,
                                onConsumeExportTrigger = { editorExportTrigger = false },
                                showOutlineExternalTrigger = editorOutlineTrigger,
                                onConsumeOutlineTrigger = { editorOutlineTrigger = false },
                                showMoveExternalTrigger = editorMoveTrigger,
                                onConsumeMoveTrigger = { editorMoveTrigger = false },
                            )
                        }

                        AppScreen.Templates -> {
                            TemplatesScreen(
                                state = templatesState,
                                onBack = { currentScreen = AppScreen.Home(HomeTab.NOTES) },
                                onSearchChange = templatesVm::setSearchQuery,
                                onCreateNew = { templatesVm.openNewTemplateEditor(preferences.defaultCollection) },
                                onUseTemplate = { tpl ->
                                    libraryVm.createNote(tpl, preferences.defaultCollection) { newId ->
                                        openNote(newId)
                                    }
                                },
                                onEditTemplate = templatesVm::openEditTemplateEditor,
                                onDuplicateTemplate = { tpl -> templatesVm.duplicateTemplate(tpl, openEditorAfter = false) },
                                onDuplicateAndEdit = { tpl -> templatesVm.duplicateTemplate(tpl, openEditorAfter = true) },
                                onDeleteTemplate = { id ->
                                    templatesVm.deleteCustomTemplate(id) { name ->
                                        scope.launch {
                                            val res = snackbarHostState.showSnackbar(
                                                message = "Deleted template \"$name\"",
                                                actionLabel = "Undo",
                                                duration = SnackbarDuration.Short,
                                            )
                                            if (res == SnackbarResult.ActionPerformed) {
                                                templatesVm.undoDelete()
                                            } else {
                                                templatesVm.clearRecentlyDeleted()
                                            }
                                        }
                                    }
                                },
                                onOpenBackup = { currentScreen = AppScreen.Settings },
                            )
                        }

                        AppScreen.Settings -> {
                            SettingsScreen(
                                preferences = preferences,
                                onBack = { currentScreen = AppScreen.Home(HomeTab.NOTES) },
                                onThemeModeChange = settingsVm::setThemeMode,
                                onDynamicColorChange = settingsVm::setDynamicColor,
                                onFontSizeChange = settingsVm::setEditorFontSize,
                                onLineNumbersChange = settingsVm::setShowLineNumbers,
                                onWordWrapChange = settingsVm::setWordWrap,
                                onAutoSaveChange = settingsVm::setAutoSave,
                                onIndentSpacesChange = settingsVm::setIndentSpaces,
                                onReadingStatsChange = settingsVm::setShowReadingStats,
                                onCodeLineNumbersChange = settingsVm::setShowCodeLineNumbers,
                                onDefaultCollectionChange = settingsVm::setDefaultCollection,
                                onAutoUpdateLinksChange = settingsVm::setAutoUpdateLinksOnRename,
                                noteCount = libraryState.allNotes.size,
                                collectionCount = libraryState.collections.count { it.value > 0 },
                                isBackupWorking = backupState.isWorking,
                                backupProgressLabel = backupState.progressLabel,
                                onBackupIncludeManifestChange = backupVm::setIncludeManifest,
                                onBackupOrganizeByCollectionChange = backupVm::setOrganizeByCollection,
                                onBackupIncludeTemplatesChange = backupVm::setIncludeTemplates,
                                onBackupIncludeAttachmentsChange = backupVm::setIncludeAttachments,
                                onExportVaultZip = {
                                    exportVaultLauncher.launch(VaultBackupCodec.defaultBackupFileName())
                                },
                                onShareVaultZip = backupVm::shareVaultBackup,
                                onRestoreVaultZip = {
                                    restoreVaultLauncher.launch(
                                        arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream", "*/*"),
                                    )
                                },
                                customTemplateCount = templatesState.customTemplates.size,
                                builtInTemplateCount = templatesState.builtInTemplates.size,
                                attachmentCount = attachmentCount,
                                onOpenTemplates = { currentScreen = AppScreen.Templates },
                                syncCardsContent = {
                                    CloudBackupSettingsCard(
                                        preferences = preferences,
                                        authState = cloudAuthState,
                                        cloudState = cloudSyncState,
                                        onSignInClick = {
                                            syncVm.setSigningIn(true)
                                            onGoogleSignInClicked(
                                                context = context,
                                                credentialManager = credentialManager,
                                                scope = scope,
                                                onAuthSuccess = { syncVm.onGoogleSignInSuccess() },
                                                onAuthError = { msg -> syncVm.onGoogleSignInError(msg) },
                                                onAuthCancelled = { syncVm.onGoogleSignInCancelled() },
                                            )
                                        },
                                        onSignOutClick = {
                                            signOutGoogle(
                                                credentialManager = credentialManager,
                                                scope = scope,
                                                onSignOutComplete = { syncVm.onCloudSignedOutComplete() },
                                            )
                                        },
                                        onSyncNowClick = syncVm::syncCloudNow,
                                        onAutoSyncChange = syncVm::setCloudAutoSync,
                                        onIncludePhotosChange = syncVm::setCloudIncludePhotos,
                                    )
                                    SyncthingSettingsCard(
                                        preferences = preferences,
                                        syncthingState = syncthingSyncState,
                                        onConnectFolderClick = { syncthingFolderLauncher.launch(null) },
                                        onDisconnectClick = {
                                            syncVm.disconnectSyncthing(preferences.syncthingTreeUri)
                                        },
                                        onSyncNowClick = syncVm::syncSyncthingNow,
                                        onAutoSyncChange = syncVm::setSyncthingAutoSync,
                                        onIncludeAttachmentsChange = syncVm::setSyncthingIncludeAttachments,
                                    )
                                },
                            )
                        }
                    }
                }
            }

            // Global Quick Switcher & Command Palette Overlay
            QuickSwitcherOverlay(
                visible = paletteVisible,
                notes = libraryState.allNotes,
                fullTextResults = searchState.paletteResults,
                recentNoteIds = preferences.recentNoteIds,
                commands = commands,
                initialMode = paletteInitialMode,
                onSearchQueryChange = searchVm::searchForPalette,
                onOpenNote = openNote,
                onOpenNoteWithMatch = openNoteWithMatch,
                onCreateNoteByTitle = { title ->
                    libraryVm.createNoteWithTitle(title, preferences.defaultCollection, openNote)
                },
                onDismiss = { paletteVisible = false },
            )
        }

        if (showTemplateSheet) {
            TemplatePickerSheet(
                customTemplates = templatesState.customTemplates,
                builtInTemplates = templatesState.builtInTemplates,
                onSelectTemplate = { tpl ->
                    libraryVm.createNote(tpl, preferences.defaultCollection) { newId ->
                        openNote(newId)
                    }
                },
                onDailyNote = {
                    libraryVm.openOrCreateDailyNote { newId ->
                        openNote(newId)
                    }
                },
                onManageTemplates = {
                    currentScreen = AppScreen.Templates
                },
                onDismiss = { showTemplateSheet = false },
            )
        }

        templatesState.editorDraft?.let { draft ->
            TemplateEditorDialog(
                draft = draft,
                availableCollections = libraryState.collections.keys.toList(),
                knownTitlesLower = libraryState.allNotes.map { it.note.titleLower }.toSet(),
                showCodeLineNumbers = preferences.showCodeLineNumbers,
                onNameChange = templatesVm::updateDraftName,
                onDescriptionChange = templatesVm::updateDraftDescription,
                onDefaultTitleChange = templatesVm::updateDraftDefaultTitle,
                onCollectionChange = templatesVm::updateDraftCollection,
                onBodyChange = templatesVm::updateDraftBody,
                onFocusField = templatesVm::setFocusedField,
                onTogglePreview = templatesVm::toggleDraftPreview,
                onInsertPlaceholder = templatesVm::insertPlaceholder,
                onSave = templatesVm::saveDraft,
                onRequestClose = templatesVm::requestCloseEditor,
                onCancelDiscard = templatesVm::cancelDiscardConfirm,
                onConfirmDiscard = templatesVm::forceDiscardEditor,
            )
        }

        pendingImportUri?.let { uri ->
            ImportModeDialog(
                onLinkInPlace = {
                    pendingImportUri = null
                    libraryVm.importFromSaf(uri, linkInPlace = true, collection = preferences.defaultCollection) { id ->
                        openNote(id)
                    }
                },
                onImportCopy = {
                    pendingImportUri = null
                    libraryVm.importFromSaf(uri, linkInPlace = false, collection = preferences.defaultCollection) { id ->
                        openNote(id)
                    }
                },
                onDismiss = { pendingImportUri = null },
            )
        }

        noteToRename?.let { target ->
            RenameNoteDialog(
                currentTitle = target.note.title,
                defaultUpdateLinks = preferences.autoUpdateLinksOnRename,
                onConfirm = { newTitle, updateLinks ->
                    libraryVm.renameNote(target.note.id, newTitle, updateLinks)
                    noteToRename = null
                },
                onDismiss = { noteToRename = null },
            )
        }

        noteToMove?.let { target ->
            MoveCollectionDialog(
                currentCollection = target.note.collection,
                existingCollections = libraryState.collections.keys.toList(),
                onConfirm = { newCol ->
                    libraryVm.moveToCollection(target.note.id, newCol)
                },
                onDismiss = { noteToMove = null },
            )
        }

        backupState.pendingRestore?.let { preview ->
            RestoreBackupDialog(
                preview = preview,
                onSelectPolicy = backupVm::selectConflictPolicy,
                onConfirm = backupVm::confirmRestore,
                onDismiss = backupVm::dismissRestorePreview,
            )
        }

        if (showQuickSyncSheet) {
            QuickSyncSheet(
                preferences = preferences,
                isCloudSignedIn = cloudAuthState.isSignedIn,
                cloudState = cloudSyncState,
                syncthingState = syncthingSyncState,
                onSyncAllNow = syncVm::syncAllNow,
                onOpenSettings = { currentScreen = AppScreen.Settings },
                onDismiss = { showQuickSyncSheet = false },
            )
        }
    }
}

@Composable
private fun HomeTabContent(
    tab: HomeTab,
    state: com.example.viewmodel.LibraryUiState,
    searchState: com.example.viewmodel.SearchUiState,
    tasksState: com.example.viewmodel.TasksUiState,
    libraryVm: LibraryViewModel,
    searchVm: SearchViewModel,
    tasksVm: TasksViewModel,
    onSwitchTab: (HomeTab) -> Unit,
    onOpenNote: (String) -> Unit,
    onOpenNoteAtLine: (String, Int?) -> Unit,
    onOpenNoteWithMatch: (String, String, Int) -> Unit,
    onOpenQuickSwitcher: () -> Unit,
    onImportFile: () -> Unit,
    onOpenSettings: () -> Unit,
    onRequestRename: (NoteWithStats) -> Unit,
    onRequestMove: (NoteWithStats) -> Unit,
    onRequestCreate: () -> Unit,
    onDeleteNote: (String) -> Unit,
    syncStatusButton: (@Composable () -> Unit)? = null,
) {
    AnimatedContent(
        targetState = tab,
        transitionSpec = {
            fadeIn(tween(180)) togetherWith fadeOut(tween(140))
        },
        label = "home_tab_switch",
    ) { activeTab ->
        when (activeTab) {
            HomeTab.NOTES -> LibraryScreen(
                state = state,
                onSearchChange = libraryVm::setSearchQuery,
                onFilterChange = libraryVm::setFilter,
                onClearCollection = { libraryVm.selectCollection(null) },
                onClearTag = { libraryVm.selectTag(null) },
                onClearAllFilters = libraryVm::clearAllFilters,
                onOpenNote = onOpenNote,
                onOpenDailyNote = { libraryVm.openOrCreateDailyNote(onOpenNote) },
                onImportFile = onImportFile,
                onOpenSettings = onOpenSettings,
                onOpenQuickSwitcher = onOpenQuickSwitcher,
                onOpenSearchTab = { onSwitchTab(HomeTab.SEARCH) },
                onTogglePin = libraryVm::togglePin,
                onRequestRename = onRequestRename,
                onRequestMove = onRequestMove,
                onDuplicate = libraryVm::duplicateNote,
                onDelete = onDeleteNote,
                onQuickTagClick = libraryVm::selectTag,
                onCreateFirstNote = onRequestCreate,
                syncStatusButton = syncStatusButton,
            )
            HomeTab.SEARCH -> SearchScreen(
                state = searchState,
                collections = state.collections,
                tagCounts = state.tagCounts,
                onQueryChange = searchVm::onQueryChanged,
                onSubmitQuery = searchVm::recordCurrentSearch,
                onAppendSyntaxToken = searchVm::appendSyntaxToken,
                onToggleSyntaxHints = searchVm::toggleSyntaxHints,
                onTogglePinned = searchVm::togglePinnedOnly,
                onToggleDevice = searchVm::toggleDeviceOnly,
                onSelectCollection = searchVm::selectCollection,
                onSelectTag = searchVm::selectTag,
                onSortChange = searchVm::setSort,
                onClearAll = searchVm::clearAll,
                onApplyRecentSearch = searchVm::applyRecentSearch,
                onRemoveRecentSearch = searchVm::removeRecentSearch,
                onClearRecentSearches = searchVm::clearRecentSearches,
                onOpenResult = onOpenNoteWithMatch,
                onCreateNoteByTitle = { title ->
                    libraryVm.createNoteWithTitle(title, "Inbox", onOpenNote)
                },
                onOpenQuickSwitcher = onOpenQuickSwitcher,
            )
            HomeTab.TASKS -> TasksScreen(
                uiState = tasksState,
                onSelectFilter = tasksVm::setFilter,
                onSelectCollection = tasksVm::selectCollection,
                onToggleTask = tasksVm::toggleTask,
                onOpenNote = onOpenNoteAtLine,
                onCreateNote = onRequestCreate,
                onOpenSettings = onOpenSettings,
            )
            HomeTab.INDEX -> IndexScreen(
                state = state,
                onSelectCollection = { col ->
                    libraryVm.clearAllFilters()
                    libraryVm.selectCollection(col)
                    onSwitchTab(HomeTab.NOTES)
                },
                onSelectTag = { tag ->
                    libraryVm.clearAllFilters()
                    libraryVm.selectTag(tag)
                    onSwitchTab(HomeTab.NOTES)
                },
                onShowOrphans = {
                    libraryVm.clearAllFilters()
                    libraryVm.setFilter(LibraryFilter.ORPHANS)
                    onSwitchTab(HomeTab.NOTES)
                },
                onOpenGraph = { onSwitchTab(HomeTab.GRAPH) },
                onOpenQuickSwitcher = onOpenQuickSwitcher,
            )
            HomeTab.GRAPH -> GraphScreen(
                state = state,
                onToggleShowOrphans = libraryVm::toggleShowOrphansInGraph,
                onSelectCollectionFilter = libraryVm::setGraphCollectionFilter,
                onOpenNote = onOpenNote,
                onOpenQuickSwitcher = onOpenQuickSwitcher,
            )
        }
    }
}

private fun tabIcon(tab: HomeTab, selected: Boolean) = when (tab) {
    HomeTab.NOTES -> if (selected) Icons.Rounded.Description else Icons.Outlined.Description
    HomeTab.SEARCH -> if (selected) Icons.Rounded.Search else Icons.Outlined.Search
    HomeTab.TASKS -> if (selected) Icons.Rounded.TaskAlt else Icons.Outlined.TaskAlt
    HomeTab.INDEX -> if (selected) Icons.Rounded.FolderCopy else Icons.Outlined.FolderCopy
    HomeTab.GRAPH -> if (selected) Icons.Rounded.Hub else Icons.Outlined.Hub
}
