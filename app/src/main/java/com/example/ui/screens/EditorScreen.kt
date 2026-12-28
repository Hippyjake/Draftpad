package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PostAdd
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import java.io.File
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.AppPreferences
import com.example.data.AttachmentStore
import com.example.data.SourceType
import com.example.data.UnlinkedMention
import com.example.markdown.ExportOptions
import com.example.markdown.MarkdownParser
import com.example.markdown.MarkdownVisualTransformation
import com.example.ui.components.CreateWikiPageDialog
import com.example.ui.components.ExportBottomSheet
import com.example.ui.components.FindReplaceBar
import com.example.ui.components.FormattingToolbarWithAutocomplete
import com.example.ui.components.MarkdownPreview
import com.example.ui.components.MoveCollectionDialog
import com.example.ui.components.NoteAttachmentsSheet
import com.example.ui.components.OutlineAndLinksSheet
import com.example.ui.components.PhotoLightboxDialog
import com.example.ui.components.PhotoSourceSheet
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalSyntaxColors
import com.example.viewmodel.EditorUiState
import com.example.viewmodel.EditorViewMode
import com.example.viewmodel.FormatAction
import com.example.viewmodel.SaveStatus
import com.example.viewmodel.SlashCommandKind
import com.example.viewmodel.WikiHopDirection

@Composable
fun EditorScreen(
    state: EditorUiState,
    preferences: AppPreferences,
    collections: List<String>,
    onBack: () -> Unit,
    onTitleChange: (String) -> Unit,
    onContentChange: (androidx.compose.ui.text.input.TextFieldValue) -> Unit,
    onModeChange: (EditorViewMode) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onSaveNow: () -> Unit,
    onFormatAction: (FormatAction) -> Unit,
    onSelectAutocomplete: (String) -> Unit,
    onSelectSlashCommand: (SlashCommandKind) -> Unit,
    onInsertTodayDate: () -> Unit,
    onToggleFocusMode: () -> Unit,
    onOpenQuickSwitcher: () -> Unit,
    onJumpBreadcrumb: (Int) -> Unit,
    onToggleTask: (Int) -> Unit,
    onWikiLinkClick: (String) -> Unit,
    onConfirmCreateWiki: () -> Unit,
    onDismissCreateWiki: () -> Unit,
    onTagClick: (String) -> Unit,
    onOpenNoteById: (String) -> Unit,
    onConvertMention: (UnlinkedMention) -> Unit,
    onToggleFind: () -> Unit,
    onFindQueryChange: (String) -> Unit,
    onReplaceQueryChange: (String) -> Unit,
    onFindPrev: () -> Unit,
    onFindNext: () -> Unit,
    onReplaceCurrent: () -> Unit,
    onReplaceAll: () -> Unit,
    onJumpToLine: (Int) -> Unit,
    onScrollFractionChange: (Float) -> Unit = {},
    onClearScrollRequest: () -> Unit,
    onUpdateExportOptions: ((ExportOptions) -> ExportOptions) -> Unit,
    onExportSaveFile: () -> Unit,
    onExportPrintPdf: () -> Unit,
    onExportShare: () -> Unit,
    onSaveCopyToDevice: () -> Unit,
    onMoveCollection: (String) -> Unit,
    onDetachToInternal: () -> Unit,
    onRelinkExternal: () -> Unit,
    onCopiedCode: () -> Unit,
    onSaveAsTemplate: () -> Unit = {},
    attachmentStore: AttachmentStore? = null,
    onAttachPhoto: (fileName: String) -> Unit = {},
    onRemovePhoto: (fileName: String) -> Unit = {},
    onPhotoError: (message: String) -> Unit = {},
    showExportExternalTrigger: Boolean = false,
    onConsumeExportTrigger: () -> Unit = {},
    showOutlineExternalTrigger: Boolean = false,
    onConsumeOutlineTrigger: () -> Unit = {},
    showMoveExternalTrigger: Boolean = false,
    onConsumeMoveTrigger: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)

    val scope = rememberCoroutineScope()
    var showMenu by remember { mutableStateOf(false) }
    var showOutline by remember { mutableStateOf(false) }
    var showExport by remember { mutableStateOf(false) }
    var showMoveDialog by remember { mutableStateOf(false) }
    var showPhotoSource by remember { mutableStateOf(false) }
    var showAttachmentsSheet by remember { mutableStateOf(false) }
    var lightboxPhoto by remember { mutableStateOf<Pair<String, String>?>(null) }
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }

    val noteAttachmentFiles = remember(state.fieldValue.text) {
        MarkdownParser.extractAttachmentFileNames(state.fieldValue.text)
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        val store = attachmentStore ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            store.importFromUri(uri)
                .onSuccess { savedName -> onAttachPhoto(savedName) }
                .onFailure { ex -> onPhotoError(ex.message ?: "Could not attach selected photo.") }
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { success ->
        val store = attachmentStore ?: return@rememberLauncherForActivityResult
        val file = pendingCameraFile
        pendingCameraFile = null
        if (!success || file == null) {
            file?.delete()
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            store.importFromFile(file)
                .onSuccess { savedName -> onAttachPhoto(savedName) }
                .onFailure { ex -> onPhotoError(ex.message ?: "Could not save captured photo.") }
        }
    }

    fun launchGalleryPicker() {
        photoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    fun launchCameraCapture() {
        val store = attachmentStore ?: return
        runCatching {
            val (file, uri) = store.createCameraCaptureTarget()
            pendingCameraFile = file
            cameraLauncher.launch(uri)
        }.onFailure {
            pendingCameraFile = null
            onPhotoError("Camera is unavailable on this device.")
        }
    }

    LaunchedEffect(showExportExternalTrigger) {
        if (showExportExternalTrigger) {
            showExport = true
            onConsumeExportTrigger()
        }
    }
    LaunchedEffect(showOutlineExternalTrigger) {
        if (showOutlineExternalTrigger) {
            showOutline = true
            onConsumeOutlineTrigger()
        }
    }
    LaunchedEffect(showMoveExternalTrigger) {
        if (showMoveExternalTrigger) {
            showMoveDialog = true
            onConsumeMoveTrigger()
        }
    }

    val colorScheme = MaterialTheme.colorScheme
    val previewListState = rememberLazyListState()
    val editorScrollState = rememberScrollState()
    var isSyncingScroll by remember { mutableStateOf(false) }

    val totalLines = remember(state.fieldValue.text) {
        maxOf(1, state.fieldValue.text.count { it == '\n' } + 1)
    }

    // Helper: scroll Preview LazyColumn to match a normalized line position (0f..1f)
    suspend fun scrollPreviewToFraction(fraction: Float) {
        val blocks = state.parsed.blocks
        if (blocks.isEmpty()) return
        val clamped = fraction.coerceIn(0f, 1f)
        if (clamped <= 0.001f) {
            previewListState.scrollToItem(0, 0)
            return
        }
        if (clamped >= 0.995f) {
            val lastIdx = (previewListState.layoutInfo.totalItemsCount - 1).coerceAtLeast(blocks.lastIndex)
            previewListState.scrollToItem(lastIdx, 10_000)
            return
        }
        val targetLine = clamped * maxOf(1, totalLines - 1)
        val blockIdx = blocks.indexOfLast { it.startLine <= targetLine }.coerceAtLeast(0)
        val blockStart = blocks[blockIdx].startLine.toFloat()
        val nextStart = blocks.getOrNull(blockIdx + 1)?.startLine?.toFloat() ?: maxOf(blockStart + 1f, totalLines.toFloat())
        val span = (nextStart - blockStart).coerceAtLeast(1f)
        val withinBlock = ((targetLine - blockStart) / span).coerceIn(0f, 1f)
        val visibleSize = previewListState.layoutInfo.visibleItemsInfo
            .firstOrNull { it.index == blockIdx }?.size ?: 0
        val offsetPx = if (visibleSize > 0) (withinBlock * visibleSize).roundToInt() else 0
        previewListState.scrollToItem(blockIdx, offsetPx)
    }

    // Helper: derive normalized line position (0f..1f) from current Preview scroll
    fun computePreviewFraction(): Float {
        val blocks = state.parsed.blocks
        if (blocks.isEmpty()) return 0f
        if (!previewListState.canScrollBackward) return 0f
        if (!previewListState.canScrollForward) return 1f
        val firstIdx = previewListState.firstVisibleItemIndex.coerceIn(0, blocks.lastIndex)
        val blockStart = blocks[firstIdx].startLine.toFloat()
        val nextStart = blocks.getOrNull(firstIdx + 1)?.startLine?.toFloat() ?: maxOf(blockStart + 1f, totalLines.toFloat())
        val span = (nextStart - blockStart).coerceAtLeast(1f)
        val itemSize = previewListState.layoutInfo.visibleItemsInfo
            .firstOrNull { it.index == firstIdx }?.size ?: 1
        val inBlock = (previewListState.firstVisibleItemScrollOffset.toFloat() / maxOf(1, itemSize)).coerceIn(0f, 1f)
        val linePos = blockStart + inBlock * span
        return (linePos / maxOf(1f, (totalLines - 1).toFloat())).coerceIn(0f, 1f)
    }

    // Smooth breathing pulse for the status dot while saving
    val infiniteTransition = rememberInfiniteTransition(label = "save_pulse_transition")
    val savingPulse by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.45f,
        animationSpec = infiniteRepeatable(
            animation = tween(550),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "save_dot_scale",
    )
    val saveDotColor by animateColorAsState(
        targetValue = when (state.saveStatus) {
            SaveStatus.SAVED -> colorScheme.primary
            SaveStatus.SAVING -> colorScheme.secondary
            SaveStatus.UNSAVED -> colorScheme.tertiary
        },
        animationSpec = tween(220),
        label = "save_dot_color",
    )

    // Jump both Editor and Preview to explicit line requests (Outline, Search, Find Next/Prev)
    LaunchedEffect(state.scrollToLineRequest, state.parsed.blocks.size) {
        val targetLine = state.scrollToLineRequest ?: return@LaunchedEffect
        val fraction = if (totalLines > 1) (targetLine.toFloat() / (totalLines - 1).toFloat()).coerceIn(0f, 1f) else 0f
        onScrollFractionChange(fraction)
        isSyncingScroll = true
        try {
            if (state.parsed.blocks.isNotEmpty()) {
                val blockIdx = state.parsed.blocks.indexOfLast { it.startLine <= targetLine }.coerceAtLeast(0)
                previewListState.animateScrollToItem(blockIdx)
            }
            if (editorScrollState.maxValue > 0) {
                val targetPx = (fraction * editorScrollState.maxValue).roundToInt()
                editorScrollState.scrollTo(targetPx)
            }
        } finally {
            isSyncingScroll = false
        }
        onClearScrollRequest()
    }

    val density = LocalDensity.current
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    val isImeVisible = imeBottomPx > 0
    val latestIsImeVisible by rememberUpdatedState(isImeVisible)
    val latestOnScrollFractionChange by rememberUpdatedState(onScrollFractionChange)
    val latestSavedScrollFraction by rememberUpdatedState(state.savedScrollFraction)
    val latestHasParsedBlocks by rememberUpdatedState(state.parsed.blocks.isNotEmpty())

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background),
    ) {
        val isWide = maxWidth >= 720.dp
        val effectiveMode = when {
            isWide -> state.viewMode
            state.viewMode == EditorViewMode.SPLIT -> EditorViewMode.PREVIEW
            else -> state.viewMode
        }
        val latestEffectiveMode by rememberUpdatedState(effectiveMode)
        var editorHasFocus by remember(effectiveMode, state.note?.id) { mutableStateOf(false) }
        val latestEditorHasFocus by rememberUpdatedState(editorHasFocus)
        var hasRestoredForKey by remember(effectiveMode, state.note?.id) { mutableStateOf(false) }

        LaunchedEffect(isWide) {
            if (isWide && state.viewMode == EditorViewMode.EDIT && state.note != null) {
                onModeChange(EditorViewMode.SPLIT)
            }
        }

        // Restore saved scroll fraction ONCE per (mode, note) entry — never fight IME resize or user typing.
        LaunchedEffect(effectiveMode, state.note?.id) {
            if (hasRestoredForKey) return@LaunchedEffect
            if (state.scrollToLineRequest != null) {
                hasRestoredForKey = true
                return@LaunchedEffect
            }
            val target = latestSavedScrollFraction
            if (target <= 0.001f) {
                hasRestoredForKey = true
                return@LaunchedEffect
            }
            // Wait until layout measures scrollable content, unless the user already interacted or opened the keyboard.
            if (effectiveMode == EditorViewMode.EDIT || effectiveMode == EditorViewMode.SPLIT) {
                val max = snapshotFlow { editorScrollState.maxValue }
                    .first { it > 0 || latestIsImeVisible || latestEditorHasFocus || editorScrollState.isScrollInProgress }
                if (max > 0 && !latestIsImeVisible && !latestEditorHasFocus && !editorScrollState.isScrollInProgress) {
                    isSyncingScroll = true
                    try {
                        editorScrollState.scrollTo((target * max).roundToInt())
                    } finally {
                        isSyncingScroll = false
                    }
                }
            }
            if ((effectiveMode == EditorViewMode.PREVIEW || effectiveMode == EditorViewMode.SPLIT) &&
                !latestIsImeVisible &&
                !previewListState.isScrollInProgress
            ) {
                if (!latestHasParsedBlocks) {
                    snapshotFlow { latestHasParsedBlocks }
                        .first { it || latestIsImeVisible || previewListState.isScrollInProgress }
                }
                if (latestHasParsedBlocks && !latestIsImeVisible && !previewListState.isScrollInProgress) {
                    isSyncingScroll = true
                    try {
                        scrollPreviewToFraction(target)
                    } finally {
                        isSyncingScroll = false
                    }
                }
            }
            hasRestoredForKey = true
        }

        // Live sync: dragging Editor drives saved fraction and Preview (when visible in Split)
        LaunchedEffect(editorScrollState, state.note?.id) {
            snapshotFlow { editorScrollState.value to editorScrollState.isScrollInProgress }
                .distinctUntilChanged()
                .collectLatest { (value, dragging) ->
                    if (isSyncingScroll || !dragging) return@collectLatest
                    hasRestoredForKey = true
                    val max = editorScrollState.maxValue
                    if (max <= 0) return@collectLatest
                    val fraction = (value.toFloat() / max.toFloat()).coerceIn(0f, 1f)
                    latestOnScrollFractionChange(fraction)
                    if (latestEffectiveMode == EditorViewMode.SPLIT) {
                        isSyncingScroll = true
                        try {
                            scrollPreviewToFraction(fraction)
                        } finally {
                            isSyncingScroll = false
                        }
                    }
                }
        }

        // Live sync: dragging Preview drives saved fraction and Editor (when visible in Split)
        LaunchedEffect(previewListState, state.note?.id) {
            snapshotFlow {
                Triple(
                    previewListState.firstVisibleItemIndex,
                    previewListState.firstVisibleItemScrollOffset,
                    previewListState.isScrollInProgress,
                )
            }
                .distinctUntilChanged()
                .collectLatest { (_, _, dragging) ->
                    if (isSyncingScroll || !dragging) return@collectLatest
                    hasRestoredForKey = true
                    val fraction = computePreviewFraction()
                    latestOnScrollFractionChange(fraction)
                    if (latestEffectiveMode == EditorViewMode.SPLIT && editorScrollState.maxValue > 0) {
                        isSyncingScroll = true
                        try {
                            editorScrollState.scrollTo((fraction * editorScrollState.maxValue).roundToInt())
                        } finally {
                            isSyncingScroll = false
                        }
                    }
                }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Collapsible Top Editor App Bar + Breadcrumb + Mode Bar
                AnimatedVisibility(
                    visible = !state.isFocusMode,
                    enter = expandVertically(tween(220)) + fadeIn(tween(180)),
                    exit = shrinkVertically(tween(180)) + fadeOut(tween(140)),
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier.testTag("editor_back_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = stringResource(R.string.action_back),
                                )
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                BasicTextField(
                                    value = state.title,
                                    onValueChange = onTitleChange,
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.titleMedium.copy(
                                        color = colorScheme.onSurface,
                                    ),
                                    cursorBrush = SolidColor(colorScheme.primary),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("editor_title_input"),
                                    decorationBox = { inner ->
                                        if (state.title.isEmpty()) {
                                            Text(
                                                "Untitled Note",
                                                style = MaterialTheme.typography.titleMedium,
                                                color = colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                            )
                                        }
                                        inner()
                                    },
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .graphicsLayer {
                                                val s = if (state.saveStatus == SaveStatus.SAVING) savingPulse else 1f
                                                scaleX = s
                                                scaleY = s
                                            }
                                            .clip(CircleShape)
                                            .background(saveDotColor),
                                    )
                                    val label = when {
                                        state.saveStatus == SaveStatus.SAVING -> "Saving…"
                                        state.saveStatus == SaveStatus.UNSAVED -> "Unsaved"
                                        state.note?.sourceType == SourceType.LINKED_DEVICE -> "Device"
                                        else -> state.note?.collection ?: "Saved"
                                    }
                                    Text(
                                        text = if (state.wikiTrail.isNotEmpty()) "$label · Wiki" else label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colorScheme.onSurfaceVariant,
                                    )
                                }
                            }

                            IconButton(
                                onClick = onOpenQuickSwitcher,
                                modifier = Modifier.testTag("editor_quick_switcher_button"),
                            ) {
                                Icon(
                                    Icons.Outlined.Terminal,
                                    contentDescription = "Quick switcher and commands",
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            IconButton(
                                onClick = onUndo,
                                enabled = state.canUndo,
                                modifier = Modifier.testTag("editor_undo_button"),
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.Undo,
                                    contentDescription = stringResource(R.string.action_undo),
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            IconButton(
                                onClick = onRedo,
                                enabled = state.canRedo,
                                modifier = Modifier.testTag("editor_redo_button"),
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.Redo,
                                    contentDescription = stringResource(R.string.action_redo),
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Box {
                                IconButton(
                                    onClick = { showMenu = true },
                                    modifier = Modifier.testTag("editor_more_button"),
                                ) {
                                    Icon(
                                        Icons.Outlined.MoreVert,
                                        contentDescription = stringResource(R.string.action_more),
                                    )
                                }
                                DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                                    DropdownMenuItem(
                                        text = { Text("Focus mode") },
                                        leadingIcon = { Icon(Icons.Outlined.Fullscreen, contentDescription = null) },
                                        onClick = {
                                            showMenu = false
                                            onToggleFocusMode()
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Outline & links") },
                                        leadingIcon = { Icon(Icons.Outlined.FormatListBulleted, contentDescription = null) },
                                        onClick = {
                                            showMenu = false
                                            showOutline = true
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Save now") },
                                        leadingIcon = { Icon(Icons.Outlined.Save, contentDescription = null) },
                                        onClick = {
                                            showMenu = false
                                            onSaveNow()
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Find & replace") },
                                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                                        onClick = {
                                            showMenu = false
                                            onToggleFind()
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Insert today's date") },
                                        leadingIcon = { Icon(Icons.Outlined.CalendarToday, contentDescription = null) },
                                        onClick = {
                                            showMenu = false
                                            onInsertTodayDate()
                                        },
                                    )
                                    if (attachmentStore != null) {
                                        DropdownMenuItem(
                                            text = { Text("Attach photo") },
                                            leadingIcon = { Icon(Icons.Outlined.AddPhotoAlternate, contentDescription = null) },
                                            onClick = {
                                                showMenu = false
                                                showPhotoSource = true
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    if (noteAttachmentFiles.isEmpty()) "Photos in note"
                                                    else "Photos in note (${noteAttachmentFiles.size})"
                                                )
                                            },
                                            leadingIcon = { Icon(Icons.Outlined.PhotoLibrary, contentDescription = null) },
                                            onClick = {
                                                showMenu = false
                                                showAttachmentsSheet = true
                                            },
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text("Export HTML / PDF") },
                                        leadingIcon = { Icon(Icons.Outlined.FileDownload, contentDescription = null) },
                                        onClick = {
                                            showMenu = false
                                            showExport = true
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Save copy (.md) to device") },
                                        leadingIcon = { Icon(Icons.Outlined.FileUpload, contentDescription = null) },
                                        onClick = {
                                            showMenu = false
                                            onSaveCopyToDevice()
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Move to collection") },
                                        leadingIcon = { Icon(Icons.Outlined.DriveFileMove, contentDescription = null) },
                                        onClick = {
                                            showMenu = false
                                            showMoveDialog = true
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Save as template") },
                                        leadingIcon = { Icon(Icons.Outlined.PostAdd, contentDescription = null) },
                                        onClick = {
                                            showMenu = false
                                            onSaveAsTemplate()
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Share Markdown") },
                                        leadingIcon = { Icon(Icons.Outlined.Share, contentDescription = null) },
                                        onClick = {
                                            showMenu = false
                                            onExportShare()
                                        },
                                    )
                                }
                            }
                        }

                        // Animated Wiki Breadcrumb Trail
                        AnimatedVisibility(
                            visible = state.wikiTrail.isNotEmpty(),
                            enter = expandVertically(tween(200)) + fadeIn(tween(180)),
                            exit = shrinkVertically(tween(160)) + fadeOut(tween(130)),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 16.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                state.wikiTrail.forEachIndexed { idx, crumb ->
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = colorScheme.surfaceContainerHigh,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .clickable { onJumpBreadcrumb(idx) }
                                            .testTag("wiki_crumb_$idx"),
                                    ) {
                                        Text(
                                            text = crumb.title,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colorScheme.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                                Text(
                                    text = state.title.ifBlank { "Current" },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 4.dp),
                                )
                            }
                        }

                        // Segmented Mode Switcher: Edit | Preview (phone) or Edit | Split | Preview (tablet/wide)
                        val modes = if (isWide) {
                            listOf(EditorViewMode.EDIT, EditorViewMode.SPLIT, EditorViewMode.PREVIEW)
                        } else {
                            listOf(EditorViewMode.EDIT, EditorViewMode.PREVIEW)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.weight(1f)) {
                                modes.forEachIndexed { index, mode ->
                                    val label = when (mode) {
                                        EditorViewMode.EDIT -> stringResource(R.string.mode_edit)
                                        EditorViewMode.SPLIT -> stringResource(R.string.mode_split)
                                        EditorViewMode.PREVIEW -> stringResource(R.string.mode_preview)
                                    }
                                    SegmentedButton(
                                        selected = effectiveMode == mode,
                                        onClick = { onModeChange(mode) },
                                        shape = SegmentedButtonDefaults.itemShape(index, modes.size),
                                        modifier = Modifier.testTag("mode_tab_${mode.name.lowercase()}"),
                                    ) {
                                        Text(label)
                                    }
                                }
                            }
                            IconButton(
                                onClick = { showExport = true },
                                modifier = Modifier.testTag("editor_quick_export_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.FileDownload,
                                    contentDescription = stringResource(R.string.action_export),
                                    tint = colorScheme.primary,
                                )
                            }
                        }
                    }
                }

                // External file warning banner if SAF permissions revoked
                AnimatedVisibility(visible = state.externalWarning != null && !state.isFocusMode) {
                    Surface(
                        color = colorScheme.tertiaryContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Outlined.WarningAmber,
                                    contentDescription = null,
                                    tint = colorScheme.onTertiaryContainer,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = state.externalWarning.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorScheme.onTertiaryContainer,
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = onDetachToInternal) { Text("Keep local copy") }
                                TextButton(onClick = onRelinkExternal) { Text("Relink file") }
                            }
                        }
                    }
                }

                // Expandable Find & Replace bar
                AnimatedVisibility(
                    visible = state.findVisible && !state.isFocusMode,
                    enter = expandVertically(tween(180)) + fadeIn(tween(160)),
                    exit = shrinkVertically(tween(140)) + fadeOut(tween(120)),
                ) {
                    FindReplaceBar(
                        findQuery = state.findQuery,
                        replaceQuery = state.replaceQuery,
                        matchCount = state.matchIndices.size,
                        activeIndex = state.activeMatchIndex,
                        onFindChange = onFindQueryChange,
                        onReplaceChange = onReplaceQueryChange,
                        onPrev = onFindPrev,
                        onNext = onFindNext,
                        onReplace = onReplaceCurrent,
                        onReplaceAll = onReplaceAll,
                        onClose = onToggleFind,
                    )
                }

                if (!state.isFocusMode) {
                    HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.5f))
                }

                // Main Workspace Area with Spatial Wiki-Hop Transitions
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    AnimatedContent(
                        targetState = state.note?.id ?: "",
                        transitionSpec = {
                            when (state.lastHopDirection) {
                                WikiHopDirection.FORWARD -> (
                                    slideInHorizontally(tween(240)) { it / 4 } + fadeIn(tween(200))
                                    ) togetherWith (
                                    slideOutHorizontally(tween(200)) { -it / 5 } + fadeOut(tween(160))
                                    )
                                WikiHopDirection.BACK -> (
                                    slideInHorizontally(tween(240)) { -it / 4 } + fadeIn(tween(200))
                                    ) togetherWith (
                                    slideOutHorizontally(tween(200)) { it / 5 } + fadeOut(tween(160))
                                    )
                                WikiHopDirection.NONE -> fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                            }
                        },
                        label = "wiki_note_transition",
                    ) { _ ->
                        if (effectiveMode == EditorViewMode.SPLIT) {
                            Row(modifier = Modifier.fillMaxSize()) {
                                SyntaxEditorPane(
                                    state = state,
                                    preferences = preferences,
                                    verticalScroll = editorScrollState,
                                    onContentChange = onContentChange,
                                    onFocusChanged = { editorHasFocus = it },
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                )
                                VerticalDivider(color = colorScheme.outlineVariant)
                                MarkdownPreview(
                                    parsed = state.parsed,
                                    knownTitlesLower = state.knownTitlesLower,
                                    backlinks = state.backlinks,
                                    outgoingLinks = state.outgoingLinks,
                                    unlinkedMentions = state.unlinkedMentions,
                                    showCodeLineNumbers = preferences.showCodeLineNumbers,
                                    onToggleTask = onToggleTask,
                                    onWikiLinkClick = onWikiLinkClick,
                                    onTagClick = onTagClick,
                                    onBacklinkClick = onOpenNoteById,
                                    onConvertMention = onConvertMention,
                                    onCopiedCode = onCopiedCode,
                                    listState = previewListState,
                                    attachmentStore = attachmentStore,
                                    onPhotoClick = { fileName, caption -> lightboxPhoto = fileName to caption },
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                )
                            }
                        } else {
                            AnimatedContent(
                                targetState = effectiveMode,
                                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                                label = "editor_mode_switch",
                            ) { mode ->
                                when (mode) {
                                    EditorViewMode.EDIT, EditorViewMode.SPLIT -> {
                                        SyntaxEditorPane(
                                            state = state,
                                            preferences = preferences,
                                            verticalScroll = editorScrollState,
                                            onContentChange = onContentChange,
                                            onFocusChanged = { editorHasFocus = it },
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                    EditorViewMode.PREVIEW -> {
                                        MarkdownPreview(
                                            parsed = state.parsed,
                                            knownTitlesLower = state.knownTitlesLower,
                                            backlinks = state.backlinks,
                                            outgoingLinks = state.outgoingLinks,
                                            unlinkedMentions = state.unlinkedMentions,
                                            showCodeLineNumbers = preferences.showCodeLineNumbers,
                                            onToggleTask = onToggleTask,
                                            onWikiLinkClick = onWikiLinkClick,
                                            onTagClick = onTagClick,
                                            onBacklinkClick = onOpenNoteById,
                                            onConvertMention = onConvertMention,
                                            onCopiedCode = onCopiedCode,
                                            listState = previewListState,
                                            attachmentStore = attachmentStore,
                                            onPhotoClick = { fileName, caption -> lightboxPhoto = fileName to caption },
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Docked Formatting Toolbar + [[ Autocomplete + / Slash Strip
                AnimatedVisibility(
                    visible = !state.isFocusMode && (effectiveMode == EditorViewMode.EDIT || effectiveMode == EditorViewMode.SPLIT),
                    enter = expandVertically(tween(200)) + fadeIn(tween(160)),
                    exit = shrinkVertically(tween(160)) + fadeOut(tween(120)),
                ) {
                    FormattingToolbarWithAutocomplete(
                        autocomplete = state.wikiAutocomplete,
                        slashCommand = state.slashCommand,
                        onSelectAutocomplete = onSelectAutocomplete,
                        onSelectSlashCommand = onSelectSlashCommand,
                        onAction = onFormatAction,
                        onAddPhoto = if (attachmentStore != null) {
                            { showPhotoSource = true }
                        } else null,
                    )
                }

                // Subtle Stats Footer
                AnimatedVisibility(
                    visible = !state.isFocusMode && preferences.showReadingStats,
                    enter = expandVertically(tween(180)) + fadeIn(tween(150)),
                    exit = shrinkVertically(tween(150)) + fadeOut(tween(120)),
                ) {
                    Surface(
                        color = colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 5.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val s = state.parsed.stats
                            Text(
                                text = "${s.words} words · ${s.characters} chars · ${s.readingTimeMinutes} min read",
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "${state.backlinks.size} in · ${state.outgoingLinks.size} out · ${s.tagCount} tags",
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.primary,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }

            // Floating spring-in Exit Focus pill
            androidx.compose.animation.AnimatedVisibility(
                visible = state.isFocusMode,
                enter = scaleIn(
                    initialScale = 0.85f,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                ) + fadeIn(tween(180)),
                exit = scaleOut(tween(120), targetScale = 0.9f) + fadeOut(tween(120)),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(12.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                    tonalElevation = 4.dp,
                    border = BorderStroke(1.dp, colorScheme.outlineVariant),
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(onClick = onToggleFocusMode)
                        .testTag("exit_focus_pill"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            Icons.Outlined.FullscreenExit,
                            contentDescription = "Exit focus mode",
                            tint = colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "Exit Focus",
                            style = MaterialTheme.typography.labelMedium,
                            color = colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }

    if (showOutline) {
        OutlineAndLinksSheet(
            headings = state.parsed.headings,
            backlinks = state.backlinks,
            outgoingLinks = state.outgoingLinks,
            onJumpToLine = onJumpToLine,
            onOpenBacklink = onOpenNoteById,
            onWikiLinkClick = onWikiLinkClick,
            onDismiss = { showOutline = false },
        )
    }

    if (showExport) {
        ExportBottomSheet(
            options = state.exportOptions,
            hasHeadings = state.parsed.headings.size >= 2,
            hasBacklinks = state.backlinks.isNotEmpty(),
            onUpdateOptions = onUpdateExportOptions,
            onSaveFile = onExportSaveFile,
            onPrintPdf = onExportPrintPdf,
            onShare = onExportShare,
            onDismiss = { showExport = false },
        )
    }

    if (showMoveDialog) {
        MoveCollectionDialog(
            currentCollection = state.note?.collection ?: "Inbox",
            existingCollections = collections,
            onConfirm = onMoveCollection,
            onDismiss = { showMoveDialog = false },
        )
    }

    state.pendingUnresolvedWikiTitle?.let { pendingTitle ->
        CreateWikiPageDialog(
            title = pendingTitle,
            onConfirm = onConfirmCreateWiki,
            onDismiss = onDismissCreateWiki,
        )
    }

    if (showPhotoSource && attachmentStore != null) {
        PhotoSourceSheet(
            onPickFromGallery = { launchGalleryPicker() },
            onTakePhoto = { launchCameraCapture() },
            onDismiss = { showPhotoSource = false },
        )
    }

    if (showAttachmentsSheet && attachmentStore != null) {
        NoteAttachmentsSheet(
            fileNames = noteAttachmentFiles,
            attachmentStore = attachmentStore,
            onAddPhoto = { showPhotoSource = true },
            onViewPhoto = { fileName -> lightboxPhoto = fileName to "Photo" },
            onSharePhoto = { fileName -> attachmentStore.shareAttachment(fileName) },
            onRemovePhoto = onRemovePhoto,
            onDismiss = { showAttachmentsSheet = false },
        )
    }

    val currentLightbox = lightboxPhoto
    if (currentLightbox != null && attachmentStore != null) {
        PhotoLightboxDialog(
            fileName = currentLightbox.first,
            caption = currentLightbox.second,
            attachmentStore = attachmentStore,
            onShare = { attachmentStore.shareAttachment(currentLightbox.first) },
            onRemoveFromNote = { onRemovePhoto(currentLightbox.first) },
            onDismiss = { lightboxPhoto = null },
        )
    }
}

@Composable
private fun SyntaxEditorPane(
    state: EditorUiState,
    preferences: AppPreferences,
    verticalScroll: ScrollState,
    onContentChange: (androidx.compose.ui.text.input.TextFieldValue) -> Unit,
    onFocusChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val syntax = LocalSyntaxColors.current
    val colorScheme = MaterialTheme.colorScheme
    val horizontalScroll = rememberScrollState()

    val visualTransformation = remember(
        colorScheme.primary,
        colorScheme.secondary,
        colorScheme.onSurfaceVariant,
        syntax,
        state.knownTitlesLower,
        state.findQuery,
        state.findVisible,
        colorScheme.tertiaryContainer,
    ) {
        MarkdownVisualTransformation(
            primaryColor = colorScheme.primary,
            secondaryColor = colorScheme.secondary,
            onSurfaceVariant = colorScheme.onSurfaceVariant,
            syntax = syntax,
            knownTitlesLower = state.knownTitlesLower,
            searchQuery = if (state.findVisible) state.findQuery else "",
            searchHighlightBg = colorScheme.tertiaryContainer,
        )
    }

    val fontSize = preferences.editorFontSizeSp.sp
    val lineHeight = (preferences.editorFontSizeSp * 1.55f).sp
    val lineCount = remember(state.fieldValue.text) {
        maxOf(1, state.fieldValue.text.count { it == '\n' } + 1)
    }

    Row(
        modifier = modifier
            .background(colorScheme.background)
            .verticalScroll(verticalScroll)
            .padding(start = 12.dp, end = 12.dp, top = 14.dp, bottom = 72.dp),
    ) {
        if (preferences.showLineNumbers) {
            val gutter = remember(lineCount) { (1..lineCount).joinToString("\n") }
            Text(
                text = gutter,
                style = TextStyle(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = (preferences.editorFontSizeSp - 1).coerceAtLeast(10).sp,
                    lineHeight = lineHeight,
                    color = syntax.comment.copy(alpha = 0.6f),
                    textAlign = TextAlign.End,
                ),
                modifier = Modifier
                    .width(34.dp)
                    .padding(end = 10.dp),
            )
        }

        val fieldModifier = Modifier
            .weight(1f)
            .then(if (!preferences.wordWrap) Modifier.horizontalScroll(horizontalScroll) else Modifier)
            .padding(horizontal = 4.dp)
            .onFocusChanged { onFocusChanged(it.isFocused) }
            .testTag("markdown_editor_input")

        BasicTextField(
            value = state.fieldValue,
            onValueChange = onContentChange,
            textStyle = TextStyle(
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = fontSize,
                lineHeight = lineHeight,
                color = colorScheme.onSurface,
            ),
            cursorBrush = SolidColor(colorScheme.primary),
            visualTransformation = visualTransformation,
            modifier = fieldModifier,
            decorationBox = { inner ->
                Box(modifier = Modifier.fillMaxWidth()) {
                    if (state.fieldValue.text.isEmpty()) {
                        Text(
                            text = "Start writing Markdown… Type / for blocks, [[ for wiki links, or # for tags.",
                            style = TextStyle(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = fontSize,
                                lineHeight = lineHeight,
                                color = colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                            ),
                        )
                    }
                    inner()
                }
            },
        )
    }
}
