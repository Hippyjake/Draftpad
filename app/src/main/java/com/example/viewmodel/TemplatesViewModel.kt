package com.example.viewmodel

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.CustomTemplateEntity
import com.example.data.KnowledgeRepository
import com.example.data.NoteTemplate
import com.example.data.StarterWikiContent
import com.example.data.TemplateEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class TemplateFocusedField {
    DEFAULT_TITLE,
    BODY,
}

data class TemplateDraftSnapshot(
    val name: String,
    val description: String,
    val defaultTitle: String,
    val collection: String,
    val content: String,
)

data class TemplateEditorDraft(
    val editingId: String? = null,
    val name: String = "",
    val description: String = "",
    val defaultTitleField: TextFieldValue = TextFieldValue(""),
    val collection: String = "Inbox",
    val bodyField: TextFieldValue = TextFieldValue("# {{title}}\n\n"),
    val isPreview: Boolean = false,
    val focusedField: TemplateFocusedField = TemplateFocusedField.BODY,
    val nameError: String? = null,
    val showDiscardConfirm: Boolean = false,
    val original: TemplateDraftSnapshot = TemplateDraftSnapshot("", "", "", "Inbox", "# {{title}}\n\n"),
) {
    val isEditingExisting: Boolean get() = editingId != null
    val hasUnsavedChanges: Boolean
        get() = name != original.name ||
            description != original.description ||
            defaultTitleField.text != original.defaultTitle ||
            collection != original.collection ||
            bodyField.text != original.content
}

data class TemplatesUiState(
    val customTemplates: List<NoteTemplate> = emptyList(),
    val builtInTemplates: List<NoteTemplate> = StarterWikiContent.templates,
    val allTemplates: List<NoteTemplate> = StarterWikiContent.templates,
    val searchQuery: String = "",
    val filteredCustom: List<NoteTemplate> = emptyList(),
    val filteredBuiltIn: List<NoteTemplate> = StarterWikiContent.templates,
    val editorDraft: TemplateEditorDraft? = null,
    val statusMessage: String? = null,
    val recentlyDeleted: CustomTemplateEntity? = null,
)

class TemplatesViewModel(
    private val repository: KnowledgeRepository,
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val editorDraft = MutableStateFlow<TemplateEditorDraft?>(null)
    private val statusMessage = MutableStateFlow<String?>(null)
    private val recentlyDeleted = MutableStateFlow<CustomTemplateEntity?>(null)

    private val metaBundle = combine(
        searchQuery,
        editorDraft,
        statusMessage,
        recentlyDeleted,
    ) { q, draft, status, deleted ->
        MetaBundle(q, draft, status, deleted)
    }

    val uiState: StateFlow<TemplatesUiState> = combine(
        repository.customTemplates,
        metaBundle,
    ) { custom, meta ->
        val builtIn = StarterWikiContent.templates
        val q = meta.searchQuery.trim().lowercase()
        val matches: (NoteTemplate) -> Boolean = { tpl ->
            q.isEmpty() ||
                tpl.name.lowercase().contains(q) ||
                tpl.description.lowercase().contains(q) ||
                tpl.collection.lowercase().contains(q)
        }
        TemplatesUiState(
            customTemplates = custom,
            builtInTemplates = builtIn,
            allTemplates = custom + builtIn,
            searchQuery = meta.searchQuery,
            filteredCustom = custom.filter(matches),
            filteredBuiltIn = builtIn.filter(matches),
            editorDraft = meta.draft,
            statusMessage = meta.status,
            recentlyDeleted = meta.deleted,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = TemplatesUiState(),
    )

    fun setSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun openNewTemplateEditor(defaultCollection: String) {
        val col = defaultCollection.ifBlank { "Inbox" }
        val initialBody = "# {{title}}\n\n"
        editorDraft.value = TemplateEditorDraft(
            editingId = null,
            name = "",
            description = "",
            defaultTitleField = TextFieldValue(""),
            collection = col,
            bodyField = TextFieldValue(initialBody, TextRange(initialBody.length)),
            focusedField = TemplateFocusedField.BODY,
            original = TemplateDraftSnapshot("", "", "", col, initialBody),
        )
    }

    fun openEditTemplateEditor(template: NoteTemplate) {
        if (template.isBuiltIn) {
            duplicateTemplate(template, openEditorAfter = true)
            return
        }
        editorDraft.value = TemplateEditorDraft(
            editingId = template.id,
            name = template.name,
            description = template.description,
            defaultTitleField = TextFieldValue(template.defaultTitle, TextRange(template.defaultTitle.length)),
            collection = template.collection.ifBlank { "Inbox" },
            bodyField = TextFieldValue(template.content, TextRange(template.content.length)),
            focusedField = TemplateFocusedField.BODY,
            original = TemplateDraftSnapshot(
                name = template.name,
                description = template.description,
                defaultTitle = template.defaultTitle,
                collection = template.collection.ifBlank { "Inbox" },
                content = template.content,
            ),
        )
    }

    fun openSaveNoteAsTemplate(noteTitle: String, noteCollection: String, noteContent: String) {
        val cleanTitle = noteTitle.trim()
        val col = noteCollection.ifBlank { "Inbox" }
        val defaultName = if (cleanTitle.isBlank()) "" else "$cleanTitle Template".take(TemplateEngine.MAX_NAME_LENGTH)
        editorDraft.value = TemplateEditorDraft(
            editingId = null,
            name = defaultName,
            description = "Saved from \"$cleanTitle\"",
            defaultTitleField = TextFieldValue(cleanTitle, TextRange(cleanTitle.length)),
            collection = col,
            bodyField = TextFieldValue(noteContent, TextRange(noteContent.length)),
            focusedField = TemplateFocusedField.BODY,
            original = TemplateDraftSnapshot("", "", "", col, ""),
        )
    }

    fun updateDraftName(name: String) {
        editorDraft.value = editorDraft.value?.copy(
            name = name,
            nameError = if (name.trim().isNotEmpty() && name.trim().length <= TemplateEngine.MAX_NAME_LENGTH) {
                null
            } else {
                editorDraft.value?.nameError
            },
        )
    }

    fun updateDraftDescription(description: String) {
        editorDraft.value = editorDraft.value?.copy(description = description)
    }

    fun updateDraftDefaultTitle(value: TextFieldValue) {
        editorDraft.value = editorDraft.value?.copy(
            defaultTitleField = value,
            focusedField = TemplateFocusedField.DEFAULT_TITLE,
        )
    }

    fun updateDraftCollection(collection: String) {
        editorDraft.value = editorDraft.value?.copy(collection = collection)
    }

    fun updateDraftBody(value: TextFieldValue) {
        editorDraft.value = editorDraft.value?.copy(
            bodyField = value,
            focusedField = TemplateFocusedField.BODY,
        )
    }

    fun setFocusedField(field: TemplateFocusedField) {
        editorDraft.value = editorDraft.value?.copy(focusedField = field)
    }

    fun toggleDraftPreview(preview: Boolean) {
        editorDraft.value = editorDraft.value?.copy(isPreview = preview)
    }

    fun insertPlaceholder(token: String) {
        val draft = editorDraft.value ?: return
        if (draft.focusedField == TemplateFocusedField.DEFAULT_TITLE) {
            val current = draft.defaultTitleField
            val start = current.selection.min.coerceIn(0, current.text.length)
            val end = current.selection.max.coerceIn(0, current.text.length)
            val updated = current.text.substring(0, start) + token + current.text.substring(end)
            val caret = start + token.length
            editorDraft.value = draft.copy(
                defaultTitleField = TextFieldValue(updated, TextRange(caret)),
                isPreview = false,
            )
        } else {
            val current = draft.bodyField
            val start = current.selection.min.coerceIn(0, current.text.length)
            val end = current.selection.max.coerceIn(0, current.text.length)
            val updated = current.text.substring(0, start) + token + current.text.substring(end)
            val caret = start + token.length
            editorDraft.value = draft.copy(
                bodyField = TextFieldValue(updated, TextRange(caret)),
                isPreview = false,
            )
        }
    }

    fun requestCloseEditor() {
        val draft = editorDraft.value ?: return
        if (draft.hasUnsavedChanges) {
            editorDraft.value = draft.copy(showDiscardConfirm = true)
        } else {
            editorDraft.value = null
        }
    }

    fun cancelDiscardConfirm() {
        editorDraft.value = editorDraft.value?.copy(showDiscardConfirm = false)
    }

    fun forceDiscardEditor() {
        editorDraft.value = null
    }

    fun saveDraft() {
        val draft = editorDraft.value ?: return
        val error = TemplateEngine.validateTemplateName(draft.name)
        if (error != null) {
            editorDraft.value = draft.copy(nameError = error)
            return
        }
        viewModelScope.launch {
            val saved = repository.saveCustomTemplate(
                existingId = draft.editingId,
                name = draft.name,
                description = draft.description,
                defaultTitle = draft.defaultTitleField.text,
                collection = draft.collection,
                content = draft.bodyField.text,
            )
            editorDraft.value = null
            statusMessage.value = if (draft.isEditingExisting) {
                "Updated template \"${saved.name}\""
            } else {
                "Saved template \"${saved.name}\""
            }
        }
    }

    fun duplicateTemplate(source: NoteTemplate, openEditorAfter: Boolean = false) {
        viewModelScope.launch {
            val created = repository.duplicateTemplateAsCustom(source)
            if (openEditorAfter) {
                editorDraft.value = TemplateEditorDraft(
                    editingId = created.id,
                    name = created.name,
                    description = created.description,
                    defaultTitleField = TextFieldValue(created.defaultTitle, TextRange(created.defaultTitle.length)),
                    collection = created.collection,
                    bodyField = TextFieldValue(created.content, TextRange(created.content.length)),
                    focusedField = TemplateFocusedField.BODY,
                    original = TemplateDraftSnapshot(
                        name = created.name,
                        description = created.description,
                        defaultTitle = created.defaultTitle,
                        collection = created.collection,
                        content = created.content,
                    ),
                )
            } else {
                statusMessage.value = "Duplicated as \"${created.name}\""
            }
        }
    }

    fun deleteCustomTemplate(id: String, onDeleted: (String) -> Unit) {
        viewModelScope.launch {
            val deleted = repository.deleteCustomTemplate(id) ?: return@launch
            recentlyDeleted.value = deleted
            onDeleted(deleted.name)
        }
    }

    fun undoDelete() {
        val pending = recentlyDeleted.value ?: return
        recentlyDeleted.value = null
        viewModelScope.launch {
            repository.restoreCustomTemplate(pending)
            statusMessage.value = "Restored template \"${pending.name}\""
        }
    }

    fun clearRecentlyDeleted() {
        recentlyDeleted.value = null
    }

    fun clearStatusMessage() {
        statusMessage.value = null
    }

    private data class MetaBundle(
        val searchQuery: String,
        val draft: TemplateEditorDraft?,
        val status: String?,
        val deleted: CustomTemplateEntity?,
    )

    companion object {
        fun factory(repository: KnowledgeRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return TemplatesViewModel(repository) as T
                }
            }
    }
}
