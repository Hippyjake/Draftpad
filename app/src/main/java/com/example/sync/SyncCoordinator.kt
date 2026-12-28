package com.example.sync

import com.example.data.PreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class SyncCoordinator(
    private val preferencesRepository: PreferencesRepository,
    val cloudEngine: CloudBackupEngine,
    val syncthingEngine: SyncthingFolderEngine,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val syncMutex = Mutex()
    private var debouncedSaveJob: Job? = null

    private val _cloudState = MutableStateFlow(SyncTargetState())
    val cloudState: StateFlow<SyncTargetState> = _cloudState.asStateFlow()

    private val _syncthingState = MutableStateFlow(SyncTargetState())
    val syncthingState: StateFlow<SyncTargetState> = _syncthingState.asStateFlow()

    fun scheduleAutoSyncAfterSave() {
        debouncedSaveJob?.cancel()
        debouncedSaveJob = scope.launch {
            delay(SAVE_DEBOUNCE_MS)
            runAutoSyncIfEnabled()
        }
    }

    fun triggerSyncOnAppOpen() {
        scope.launch {
            runAutoSyncIfEnabled()
        }
    }

    private suspend fun runAutoSyncIfEnabled() {
        val prefs = preferencesRepository.preferences.first()
        if (prefs.syncthingTreeUri.isNotBlank() && prefs.syncthingAutoSync) {
            syncSyncthingInternal(prefs.syncthingTreeUri, prefs.syncthingIncludeAttachments)
        }
        if (cloudEngine.isSignedIn() && prefs.cloudAutoSync) {
            syncCloudInternal(prefs.cloudIncludePhotos)
        }
    }

    fun syncCloudNow() {
        scope.launch {
            val prefs = preferencesRepository.preferences.first()
            syncCloudInternal(prefs.cloudIncludePhotos)
        }
    }

    fun syncSyncthingNow() {
        scope.launch {
            val prefs = preferencesRepository.preferences.first()
            if (prefs.syncthingTreeUri.isNotBlank()) {
                syncSyncthingInternal(prefs.syncthingTreeUri, prefs.syncthingIncludeAttachments)
            }
        }
    }

    fun syncAllNow() {
        scope.launch {
            val prefs = preferencesRepository.preferences.first()
            if (prefs.syncthingTreeUri.isNotBlank()) {
                syncSyncthingInternal(prefs.syncthingTreeUri, prefs.syncthingIncludeAttachments)
            }
            if (cloudEngine.isSignedIn()) {
                syncCloudInternal(prefs.cloudIncludePhotos)
            }
        }
    }

    fun onCloudSignedOut() {
        _cloudState.value = SyncTargetState(phase = SyncPhase.IDLE)
    }

    fun onSyncthingDisconnected() {
        _syncthingState.value = SyncTargetState(phase = SyncPhase.IDLE)
    }

    private suspend fun syncCloudInternal(includePhotos: Boolean) {
        syncMutex.withLock {
            if (!cloudEngine.isSignedIn()) return
            _cloudState.value = _cloudState.value.copy(
                phase = SyncPhase.SYNCING,
                statusText = "Connecting to cloud…",
            )
            val summary = cloudEngine.sync(
                includePhotos = includePhotos,
                onProgress = { msg ->
                    _cloudState.value = _cloudState.value.copy(phase = SyncPhase.SYNCING, statusText = msg)
                },
            )
            val phase = when {
                summary.errorMessage == CloudBackupEngine.OFFLINE_MARKER -> SyncPhase.WAITING_OFFLINE
                summary.errorMessage != null -> SyncPhase.ERROR
                summary.conflictsCreated > 0 -> SyncPhase.CONFLICT
                else -> SyncPhase.UP_TO_DATE
            }
            val displayText = when (phase) {
                SyncPhase.WAITING_OFFLINE -> "Waiting for network"
                else -> summary.toDisplayLine()
            }
            _cloudState.value = SyncTargetState(
                phase = phase,
                statusText = displayText,
                lastSummary = if (phase == SyncPhase.WAITING_OFFLINE) _cloudState.value.lastSummary else summary,
                pendingConflicts = if (summary.conflictsCreated > 0) summary.conflictsCreated else 0,
            )
            if (phase == SyncPhase.UP_TO_DATE || phase == SyncPhase.CONFLICT) {
                preferencesRepository.setLastCloudSync(summary.timestampMs, summary.toDisplayLine())
            }
        }
    }

    private suspend fun syncSyncthingInternal(treeUri: String, includeAttachments: Boolean) {
        syncMutex.withLock {
            _syncthingState.value = _syncthingState.value.copy(
                phase = SyncPhase.SYNCING,
                statusText = "Scanning folder…",
            )
            val summary = syncthingEngine.sync(
                treeUriString = treeUri,
                includeAttachments = includeAttachments,
                onProgress = { msg ->
                    _syncthingState.value = _syncthingState.value.copy(phase = SyncPhase.SYNCING, statusText = msg)
                },
            )
            val phase = when {
                summary.errorMessage != null -> SyncPhase.ERROR
                summary.conflictsCreated > 0 -> SyncPhase.CONFLICT
                else -> SyncPhase.UP_TO_DATE
            }
            _syncthingState.value = SyncTargetState(
                phase = phase,
                statusText = summary.toDisplayLine(),
                lastSummary = summary,
                pendingConflicts = if (summary.conflictsCreated > 0) summary.conflictsCreated else 0,
            )
            if (summary.isSuccess) {
                preferencesRepository.setLastSyncthingSync(summary.timestampMs, summary.toDisplayLine())
            }
        }
    }

    companion object {
        private const val SAVE_DEBOUNCE_MS = 2_500L
    }
}
