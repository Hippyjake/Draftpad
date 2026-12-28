package com.example.data

import android.content.Context
import com.example.sync.CloudBackupEngine
import com.example.sync.SyncCoordinator
import com.example.sync.SyncthingFolderEngine

class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    val database: DraftpadDatabase = DraftpadDatabase.getInstance(appContext)
    val knowledgeRepository: KnowledgeRepository = KnowledgeRepository(appContext, database.dao())
    val preferencesRepository: PreferencesRepository = PreferencesRepository(appContext)
    val exportManager: ExportManager = ExportManager(appContext)
    val attachmentStore: AttachmentStore = AttachmentStore(appContext)
    val cloudBackupEngine: CloudBackupEngine = CloudBackupEngine(
        context = appContext,
        repository = knowledgeRepository,
        attachmentStore = attachmentStore,
        preferencesRepository = preferencesRepository,
    )
    val syncthingFolderEngine: SyncthingFolderEngine = SyncthingFolderEngine(
        context = appContext,
        repository = knowledgeRepository,
        attachmentStore = attachmentStore,
        preferencesRepository = preferencesRepository,
    )
    val syncCoordinator: SyncCoordinator = SyncCoordinator(
        preferencesRepository = preferencesRepository,
        cloudEngine = cloudBackupEngine,
        syncthingEngine = syncthingFolderEngine,
    )

    init {
        knowledgeRepository.onLocalDataChanged = {
            syncCoordinator.scheduleAutoSyncAfterSave()
        }
    }
}
