package com.example.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.AttachmentStore
import com.example.data.ConflictPolicy
import com.example.data.ExportManager
import com.example.data.KnowledgeRepository
import com.example.data.PreferencesRepository
import com.example.data.VaultArchivePreview
import com.example.data.VaultAttachmentRecord
import com.example.data.VaultBackupCodec
import com.example.data.VaultExportOptions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class RestorePreviewState(
    val archive: VaultArchivePreview,
    val newCount: Int,
    val conflictCount: Int,
    val newTemplatesCount: Int = 0,
    val conflictTemplatesCount: Int = 0,
    val newAttachmentsCount: Int = 0,
    val existingAttachmentsCount: Int = 0,
    val selectedPolicy: ConflictPolicy = ConflictPolicy.SKIP,
) {
    val totalConflictCount: Int get() = conflictCount + conflictTemplatesCount
    val totalNewCount: Int get() = newCount + newTemplatesCount + newAttachmentsCount
    val totalArchiveItems: Int get() = archive.notes.size + archive.templates.size + archive.attachments.size
}

data class BackupUiState(
    val isWorking: Boolean = false,
    val progressLabel: String = "",
    val pendingRestore: RestorePreviewState? = null,
    val statusMessage: String? = null,
)

class BackupViewModel(
    private val repository: KnowledgeRepository,
    private val exportManager: ExportManager,
    private val preferencesRepository: PreferencesRepository,
    private val attachmentStore: AttachmentStore,
) : ViewModel() {

    private val _uiState = MutableStateFlow(BackupUiState())
    val uiState: StateFlow<BackupUiState> = _uiState.asStateFlow()

    fun setIncludeManifest(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setBackupIncludeManifest(enabled) }
    }

    fun setOrganizeByCollection(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setBackupOrganizeByCollection(enabled) }
    }

    fun setIncludeTemplates(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setBackupIncludeTemplates(enabled) }
    }

    fun setIncludeAttachments(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setBackupIncludeAttachments(enabled) }
    }

    private suspend fun gatherAttachmentsForBackup(include: Boolean): List<VaultAttachmentRecord> {
        if (!include) return emptyList()
        return attachmentStore.listAllAttachmentFiles().mapNotNull { file ->
            runCatching {
                VaultAttachmentRecord(
                    fileName = file.name,
                    bytes = file.readBytes(),
                    updatedAt = file.lastModified(),
                )
            }.getOrNull()
        }
    }

    fun exportVaultToUri(uri: Uri) {
        if (_uiState.value.isWorking) return
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true, progressLabel = "Exporting vault backup…") }
            val prefs = preferencesRepository.preferences.first()
            val notes = repository.getAllNotesForBackup()
            val templates = if (prefs.backupIncludeTemplates) repository.getAllTemplatesForBackup() else emptyList()
            val attachments = gatherAttachmentsForBackup(prefs.backupIncludeAttachments)
            if (notes.isEmpty() && templates.isEmpty() && attachments.isEmpty()) {
                _uiState.update {
                    it.copy(
                        isWorking = false,
                        progressLabel = "",
                        statusMessage = "Nothing to back up yet.",
                    )
                }
                return@launch
            }
            val options = VaultExportOptions(
                includeManifest = prefs.backupIncludeManifest,
                organizeByCollection = prefs.backupOrganizeByCollection,
                includeTemplates = prefs.backupIncludeTemplates,
                includeAttachments = prefs.backupIncludeAttachments,
            )
            val result = exportManager.writeVaultZipToUri(
                uri = uri,
                notes = notes,
                options = options,
                templates = templates,
                attachments = attachments,
            )
            result.onSuccess { counts ->
                preferencesRepository.setLastBackupAt(System.currentTimeMillis())
                val parts = buildList {
                    if (counts.noteCount > 0) add("${counts.noteCount} ${if (counts.noteCount == 1) "note" else "notes"}")
                    if (counts.templateCount > 0) add("${counts.templateCount} ${if (counts.templateCount == 1) "template" else "templates"}")
                    if (counts.attachmentCount > 0) add("${counts.attachmentCount} ${if (counts.attachmentCount == 1) "photo" else "photos"}")
                }
                val summaryText = if (parts.isEmpty()) "Vault backup saved." else "Exported ${parts.joinToString(" · ")}"
                _uiState.update {
                    it.copy(
                        isWorking = false,
                        progressLabel = "",
                        statusMessage = summaryText,
                    )
                }
            }.onFailure { ex ->
                _uiState.update {
                    it.copy(
                        isWorking = false,
                        progressLabel = "",
                        statusMessage = ex.message ?: "Vault backup failed.",
                    )
                }
            }
        }
    }

    fun shareVaultBackup() {
        if (_uiState.value.isWorking) return
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true, progressLabel = "Preparing backup to share…") }
            val prefs = preferencesRepository.preferences.first()
            val notes = repository.getAllNotesForBackup()
            val templates = if (prefs.backupIncludeTemplates) repository.getAllTemplatesForBackup() else emptyList()
            val attachments = gatherAttachmentsForBackup(prefs.backupIncludeAttachments)
            if (notes.isEmpty() && templates.isEmpty() && attachments.isEmpty()) {
                _uiState.update {
                    it.copy(
                        isWorking = false,
                        progressLabel = "",
                        statusMessage = "Nothing to share yet.",
                    )
                }
                return@launch
            }
            val options = VaultExportOptions(
                includeManifest = prefs.backupIncludeManifest,
                organizeByCollection = prefs.backupOrganizeByCollection,
                includeTemplates = prefs.backupIncludeTemplates,
                includeAttachments = prefs.backupIncludeAttachments,
            )
            val fileName = VaultBackupCodec.defaultBackupFileName()
            val result = exportManager.shareVaultZip(
                fileName = fileName,
                notes = notes,
                options = options,
                templates = templates,
                attachments = attachments,
            )
            result.onSuccess {
                preferencesRepository.setLastBackupAt(System.currentTimeMillis())
                _uiState.update { it.copy(isWorking = false, progressLabel = "") }
            }.onFailure { ex ->
                _uiState.update {
                    it.copy(
                        isWorking = false,
                        progressLabel = "",
                        statusMessage = ex.message ?: "Unable to share vault backup.",
                    )
                }
            }
        }
    }

    fun inspectBackupArchive(uri: Uri) {
        if (_uiState.value.isWorking) return
        viewModelScope.launch {
            _uiState.update { it.copy(isWorking = true, progressLabel = "Reading backup archive…") }
            val previewResult = exportManager.readVaultZipPreview(uri)
            previewResult.onFailure { ex ->
                _uiState.update {
                    it.copy(
                        isWorking = false,
                        progressLabel = "",
                        statusMessage = ex.message ?: "Could not read backup archive.",
                    )
                }
                return@launch
            }
            val archive = previewResult.getOrThrow()
            if (archive.notes.isEmpty() && archive.templates.isEmpty() && archive.attachments.isEmpty()) {
                _uiState.update {
                    it.copy(
                        isWorking = false,
                        progressLabel = "",
                        statusMessage = "No notes, templates, or photos found inside this archive.",
                    )
                }
                return@launch
            }

            val existingTitlesLower = repository.getAllNoteTitles().map { it.lowercase() }.toSet()
            val noteConflicts = archive.notes.count { it.title.trim().lowercase() in existingTitlesLower }
            val newNotes = archive.notes.size - noteConflicts

            val existingTemplatesLower = repository.getAllTemplateNamesLower()
            val templateConflicts = archive.templates.count { it.name.trim().lowercase() in existingTemplatesLower }
            val newTemplates = archive.templates.size - templateConflicts

            val existingAttachmentNames = attachmentStore.listAllAttachmentFiles()
                .map { it.name.lowercase() }
                .toSet()
            val existingAttachments = archive.attachments.count { it.fileName.lowercase() in existingAttachmentNames }
            val newAttachments = archive.attachments.size - existingAttachments

            _uiState.update {
                it.copy(
                    isWorking = false,
                    progressLabel = "",
                    pendingRestore = RestorePreviewState(
                        archive = archive,
                        newCount = newNotes,
                        conflictCount = noteConflicts,
                        newTemplatesCount = newTemplates,
                        conflictTemplatesCount = templateConflicts,
                        newAttachmentsCount = newAttachments,
                        existingAttachmentsCount = existingAttachments,
                        selectedPolicy = ConflictPolicy.SKIP,
                    ),
                )
            }
        }
    }

    fun selectConflictPolicy(policy: ConflictPolicy) {
        _uiState.update { state ->
            state.copy(pendingRestore = state.pendingRestore?.copy(selectedPolicy = policy))
        }
    }

    fun dismissRestorePreview() {
        _uiState.update { it.copy(pendingRestore = null) }
    }

    fun confirmRestore() {
        val pending = _uiState.value.pendingRestore ?: return
        if (_uiState.value.isWorking) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isWorking = true,
                    progressLabel = "Restoring vault backup…",
                    pendingRestore = null,
                )
            }
            runCatching {
                val noteSummary = if (pending.archive.notes.isNotEmpty()) {
                    repository.restoreVaultNotes(pending.archive.notes, pending.selectedPolicy)
                } else {
                    null
                }
                val templateSummary = if (pending.archive.templates.isNotEmpty()) {
                    repository.restoreVaultTemplates(pending.archive.templates, pending.selectedPolicy)
                } else {
                    null
                }
                var attachmentsAdded = 0
                var attachmentsSkipped = 0
                for (att in pending.archive.attachments) {
                    val saved = attachmentStore.saveRestoredAttachment(att.fileName, att.bytes)
                    if (saved) attachmentsAdded++ else attachmentsSkipped++
                }
                Triple(noteSummary, templateSummary, attachmentsAdded to attachmentsSkipped)
            }.onSuccess { (noteSummary, templateSummary, attCounts) ->
                preferencesRepository.setLastRestoreAt(System.currentTimeMillis())
                val parts = buildList {
                    val nAdd = noteSummary?.addedCount ?: 0
                    val nRep = noteSummary?.replacedCount ?: 0
                    val nSkip = noteSummary?.skippedCount ?: 0
                    if (nAdd > 0) add("$nAdd ${if (nAdd == 1) "note" else "notes"} added")
                    if (nRep > 0) add("$nRep ${if (nRep == 1) "note" else "notes"} replaced")
                    if (nSkip > 0) add("$nSkip skipped")

                    val tAdd = templateSummary?.addedCount ?: 0
                    val tRep = templateSummary?.replacedCount ?: 0
                    if (tAdd > 0) add("$tAdd ${if (tAdd == 1) "template" else "templates"} added")
                    if (tRep > 0) add("$tRep ${if (tRep == 1) "template" else "templates"} replaced")

                    val (aAdd, _) = attCounts
                    if (aAdd > 0) add("$aAdd ${if (aAdd == 1) "photo" else "photos"} restored")
                }
                val message = if (parts.isEmpty()) "Backup processed." else "Restored: ${parts.joinToString(" · ")}"
                _uiState.update { it.copy(isWorking = false, progressLabel = "", statusMessage = message) }
            }.onFailure { ex ->
                _uiState.update {
                    it.copy(
                        isWorking = false,
                        progressLabel = "",
                        statusMessage = ex.message ?: "Restore failed.",
                    )
                }
            }
        }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    companion object {
        fun factory(
            repository: KnowledgeRepository,
            exportManager: ExportManager,
            preferencesRepository: PreferencesRepository,
            attachmentStore: AttachmentStore,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return BackupViewModel(
                    repository = repository,
                    exportManager = exportManager,
                    preferencesRepository = preferencesRepository,
                    attachmentStore = attachmentStore,
                ) as T
            }
        }
    }
}
