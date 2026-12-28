package com.example.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.R
import com.example.data.AttachmentStore
import com.example.data.KnowledgeRepository
import com.example.data.PreferencesRepository
import com.example.data.SyncEntityType
import com.example.data.SyncStateEntity
import com.example.data.SyncTarget
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

class CloudBackupEngine(
    private val context: Context,
    private val repository: KnowledgeRepository,
    private val attachmentStore: AttachmentStore,
    private val preferencesRepository: PreferencesRepository,
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(
        context.applicationContext.getString(R.string.firestore_database_id)
    ),
) {
    private val auth get() = Firebase.auth

    private fun requireUserId(): String {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            throw IllegalStateException("Sign in with Google before running Cloud Backup.")
        }
        return uid
    }

    fun isSignedIn(): Boolean = !auth.currentUser?.uid.isNullOrBlank()

    fun currentUserEmail(): String? = auth.currentUser?.email

    fun currentUserDisplayName(): String? = auth.currentUser?.displayName

    fun isOnline(): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return true
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    suspend fun sync(
        includePhotos: Boolean,
        onProgress: (String) -> Unit = {},
    ): SyncRunSummary = withContext(Dispatchers.IO) {
        val uid = try {
            requireUserId()
        } catch (e: IllegalStateException) {
            return@withContext SyncRunSummary(
                target = SyncTarget.CLOUD,
                errorMessage = e.message,
            )
        }

        if (!isOnline()) {
            return@withContext SyncRunSummary(
                target = SyncTarget.CLOUD,
                errorMessage = OFFLINE_MARKER,
            )
        }

        var uploaded = 0
        var downloaded = 0
        var deleted = 0
        var conflicts = 0
        var skipped = 0
        val now = System.currentTimeMillis()
        val deviceId = preferencesRepository.getOrCreateDeviceId()
        val userRef = db.collection("users").document(uid)

        try {
            val syncStates = repository.getSyncStatesForTarget(SyncTarget.CLOUD)
            val tombstones = repository.getAllTombstones().associateBy { it.entityType to it.syncId }

            // --- 1. Notes ---
            onProgress("Syncing notes with cloud…")
            val notesPath = "users/$uid/notes"
            val remoteNotesSnap = try {
                userRef.collection("notes").get().await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.LIST, notesPath)
                throw e
            }
            val remoteNotes = remoteNotesSnap.documents.mapNotNull { doc ->
                val data = doc.data ?: return@mapNotNull null
                RemoteNote(
                    syncId = doc.id,
                    title = (data["title"] as? String).orEmpty().ifEmpty { "Untitled Note" },
                    collection = (data["collection"] as? String).orEmpty().ifEmpty { "Inbox" },
                    content = (data["content"] as? String).orEmpty(),
                    contentHash = (data["contentHash"] as? String).orEmpty(),
                    pinned = data["pinned"] as? Boolean ?: false,
                    deleted = data["deleted"] as? Boolean ?: false,
                    clientCreatedAt = (data["clientCreatedAt"] as? Number)?.toLong() ?: 1L,
                    clientUpdatedAt = (data["clientUpdatedAt"] as? Number)?.toLong() ?: 1L,
                )
            }.associateBy { it.syncId }

            val localNotes = repository.getAllNotesForSync().associateBy { it.first.syncId }
            val allNoteIds = buildSet {
                addAll(localNotes.keys)
                addAll(remoteNotes.keys)
            }

            for (syncId in allNoteIds) {
                if (!SyncHashUtil.isSafeFirestoreId(syncId)) continue
                val localPair = localNotes[syncId]
                val localNote = localPair?.first
                val localBody = localPair?.second
                val localHash = if (localNote != null && localBody != null) {
                    SyncHashUtil.noteHash(localNote.title, localNote.collection, localBody, localNote.isPinned)
                } else null
                val remote = remoteNotes[syncId]
                val tomb = tombstones[SyncEntityType.NOTE to syncId]
                val base = syncStates[SyncEntityType.NOTE to syncId]
                val docRef = userRef.collection("notes").document(syncId)

                if (tomb != null && localNote == null) {
                    if (remote != null && !remote.deleted && tomb.deletedAt >= remote.clientUpdatedAt) {
                        writeNoteDoc(
                            docRef = docRef,
                            existsRemotely = true,
                            title = remote.title.take(300),
                            collection = remote.collection.take(120).ifEmpty { "Inbox" },
                            content = "",
                            contentHash = "deleted",
                            pinned = false,
                            deleted = true,
                            clientCreatedAt = remote.clientCreatedAt,
                            clientUpdatedAt = tomb.deletedAt,
                            deviceId = deviceId,
                        )
                        repository.deleteSyncState(SyncTarget.CLOUD, SyncEntityType.NOTE, syncId)
                        deleted++
                    } else if (remote != null && !remote.deleted && remote.clientUpdatedAt > tomb.deletedAt) {
                        repository.upsertSyncedNote(
                            syncId = syncId,
                            title = remote.title,
                            collection = remote.collection,
                            content = remote.content,
                            isPinned = remote.pinned,
                            createdAt = remote.clientCreatedAt,
                            updatedAt = remote.clientUpdatedAt,
                        )
                        val h = SyncHashUtil.noteHash(remote.title, remote.collection, remote.content, remote.pinned)
                        repository.upsertSyncState(SyncStateEntity(SyncTarget.CLOUD, SyncEntityType.NOTE, syncId, h, now))
                        downloaded++
                    }
                    continue
                }

                if (remote?.deleted == true && localNote == null) continue

                if (remote?.deleted == true && localNote != null && localHash != null) {
                    val localUnchanged = base != null && base.lastSyncedHash == localHash
                    if (localUnchanged) {
                        repository.deleteNoteBySyncIdSilently(syncId, remote.clientUpdatedAt)
                        repository.deleteSyncState(SyncTarget.CLOUD, SyncEntityType.NOTE, syncId)
                        deleted++
                        continue
                    }
                }

                if (localNote != null && localBody != null && localHash != null && (remote == null || remote.deleted)) {
                    writeNoteDoc(
                        docRef = docRef,
                        existsRemotely = remote != null,
                        title = localNote.title.take(300),
                        collection = localNote.collection.take(120).ifEmpty { "Inbox" },
                        content = localBody.take(500_000),
                        contentHash = localHash,
                        pinned = localNote.isPinned,
                        deleted = false,
                        clientCreatedAt = localNote.createdAt.coerceAtLeast(1L),
                        clientUpdatedAt = localNote.updatedAt.coerceAtLeast(1L),
                        deviceId = deviceId,
                    )
                    repository.upsertSyncState(SyncStateEntity(SyncTarget.CLOUD, SyncEntityType.NOTE, syncId, localHash, now))
                    uploaded++
                } else if (localNote == null && remote != null && !remote.deleted) {
                    repository.upsertSyncedNote(
                        syncId = syncId,
                        title = remote.title,
                        collection = remote.collection,
                        content = remote.content,
                        isPinned = remote.pinned,
                        createdAt = remote.clientCreatedAt,
                        updatedAt = remote.clientUpdatedAt,
                    )
                    val h = SyncHashUtil.noteHash(remote.title, remote.collection, remote.content, remote.pinned)
                    repository.upsertSyncState(SyncStateEntity(SyncTarget.CLOUD, SyncEntityType.NOTE, syncId, h, now))
                    downloaded++
                } else if (localNote != null && localBody != null && localHash != null && remote != null && !remote.deleted) {
                    val remoteHash = remote.contentHash.ifBlank {
                        SyncHashUtil.noteHash(remote.title, remote.collection, remote.content, remote.pinned)
                    }
                    when (ThreeWayMerge.decide(localHash, remoteHash, base?.lastSyncedHash)) {
                        MergeAction.NO_OP -> {
                            if (base?.lastSyncedHash != localHash) {
                                repository.upsertSyncState(SyncStateEntity(SyncTarget.CLOUD, SyncEntityType.NOTE, syncId, localHash, now))
                            }
                            skipped++
                        }
                        MergeAction.PUSH_LOCAL -> {
                            writeNoteDoc(
                                docRef = docRef,
                                existsRemotely = true,
                                title = localNote.title.take(300),
                                collection = localNote.collection.take(120).ifEmpty { "Inbox" },
                                content = localBody.take(500_000),
                                contentHash = localHash,
                                pinned = localNote.isPinned,
                                deleted = false,
                                clientCreatedAt = localNote.createdAt.coerceAtLeast(1L),
                                clientUpdatedAt = localNote.updatedAt.coerceAtLeast(1L),
                                deviceId = deviceId,
                            )
                            repository.upsertSyncState(SyncStateEntity(SyncTarget.CLOUD, SyncEntityType.NOTE, syncId, localHash, now))
                            uploaded++
                        }
                        MergeAction.PULL_REMOTE -> {
                            repository.upsertSyncedNote(
                                syncId = syncId,
                                title = remote.title,
                                collection = remote.collection,
                                content = remote.content,
                                isPinned = remote.pinned,
                                createdAt = remote.clientCreatedAt,
                                updatedAt = remote.clientUpdatedAt,
                            )
                            repository.upsertSyncState(SyncStateEntity(SyncTarget.CLOUD, SyncEntityType.NOTE, syncId, remoteHash, now))
                            downloaded++
                        }
                        MergeAction.CONFLICT_KEEP_BOTH -> {
                            repository.createConflictNoteCopy(
                                title = remote.title,
                                collection = remote.collection,
                                content = remote.content,
                                isPinned = remote.pinned,
                                timestampMs = remote.clientUpdatedAt.takeIf { it > 0L } ?: now,
                            )
                            writeNoteDoc(
                                docRef = docRef,
                                existsRemotely = true,
                                title = localNote.title.take(300),
                                collection = localNote.collection.take(120).ifEmpty { "Inbox" },
                                content = localBody.take(500_000),
                                contentHash = localHash,
                                pinned = localNote.isPinned,
                                deleted = false,
                                clientCreatedAt = localNote.createdAt.coerceAtLeast(1L),
                                clientUpdatedAt = now,
                                deviceId = deviceId,
                            )
                            repository.upsertSyncState(SyncStateEntity(SyncTarget.CLOUD, SyncEntityType.NOTE, syncId, localHash, now))
                            conflicts++
                        }
                    }
                }
            }

            // --- 2. Templates ---
            onProgress("Syncing custom templates…")
            val tplsPath = "users/$uid/templates"
            val remoteTplsSnap = try {
                userRef.collection("templates").get().await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.LIST, tplsPath)
                throw e
            }
            val remoteTpls = remoteTplsSnap.documents.mapNotNull { doc ->
                val data = doc.data ?: return@mapNotNull null
                RemoteTemplate(
                    syncId = doc.id,
                    name = (data["name"] as? String).orEmpty().ifEmpty { "Template" },
                    description = (data["description"] as? String).orEmpty(),
                    defaultTitle = (data["defaultTitle"] as? String).orEmpty().ifEmpty { "Untitled Note" },
                    collection = (data["collection"] as? String).orEmpty().ifEmpty { "Inbox" },
                    content = (data["content"] as? String).orEmpty(),
                    contentHash = (data["contentHash"] as? String).orEmpty(),
                    deleted = data["deleted"] as? Boolean ?: false,
                    clientCreatedAt = (data["clientCreatedAt"] as? Number)?.toLong() ?: 1L,
                    clientUpdatedAt = (data["clientUpdatedAt"] as? Number)?.toLong() ?: 1L,
                )
            }.associateBy { it.syncId }

            val localTpls = repository.getAllTemplatesForSync().associateBy { it.syncId }
            val allTplIds = buildSet {
                addAll(localTpls.keys)
                addAll(remoteTpls.keys)
            }
            for (syncId in allTplIds) {
                if (!SyncHashUtil.isSafeFirestoreId(syncId)) continue
                val localTpl = localTpls[syncId]
                val localHash = localTpl?.let {
                    SyncHashUtil.templateHash(it.name, it.description, it.defaultTitle, it.collection, it.content)
                }
                val remote = remoteTpls[syncId]
                val tomb = tombstones[SyncEntityType.TEMPLATE to syncId]
                val base = syncStates[SyncEntityType.TEMPLATE to syncId]
                val docRef = userRef.collection("templates").document(syncId)

                if (tomb != null && localTpl == null) {
                    if (remote != null && !remote.deleted && tomb.deletedAt >= remote.clientUpdatedAt) {
                        writeTemplateDoc(
                            docRef = docRef,
                            existsRemotely = true,
                            name = remote.name.take(160).ifEmpty { "Template" },
                            description = "",
                            defaultTitle = remote.defaultTitle.take(200),
                            collection = remote.collection.take(120).ifEmpty { "Inbox" },
                            content = "",
                            contentHash = "deleted",
                            deleted = true,
                            clientCreatedAt = remote.clientCreatedAt,
                            clientUpdatedAt = tomb.deletedAt,
                            deviceId = deviceId,
                        )
                        repository.deleteSyncState(SyncTarget.CLOUD, SyncEntityType.TEMPLATE, syncId)
                        deleted++
                    }
                    continue
                }
                if (remote?.deleted == true && localTpl == null) continue
                if (remote?.deleted == true && localTpl != null && base?.lastSyncedHash == localHash) {
                    repository.deleteTemplateBySyncIdSilently(syncId, remote.clientUpdatedAt)
                    repository.deleteSyncState(SyncTarget.CLOUD, SyncEntityType.TEMPLATE, syncId)
                    deleted++
                    continue
                }

                if (localTpl != null && localHash != null && (remote == null || remote.deleted)) {
                    writeTemplateDoc(
                        docRef = docRef,
                        existsRemotely = remote != null,
                        name = localTpl.name.take(160).ifEmpty { "Template" },
                        description = localTpl.description.take(500),
                        defaultTitle = localTpl.defaultTitle.take(200),
                        collection = localTpl.collection.take(120).ifEmpty { "Inbox" },
                        content = localTpl.content.take(200_000),
                        contentHash = localHash,
                        deleted = false,
                        clientCreatedAt = localTpl.createdAt.coerceAtLeast(1L),
                        clientUpdatedAt = localTpl.updatedAt.coerceAtLeast(1L),
                        deviceId = deviceId,
                    )
                    repository.upsertSyncState(SyncStateEntity(SyncTarget.CLOUD, SyncEntityType.TEMPLATE, syncId, localHash, now))
                    uploaded++
                } else if (localTpl == null && remote != null && !remote.deleted) {
                    repository.upsertSyncedTemplate(
                        syncId = syncId,
                        name = remote.name,
                        description = remote.description,
                        defaultTitle = remote.defaultTitle,
                        collection = remote.collection,
                        content = remote.content,
                        createdAt = remote.clientCreatedAt,
                        updatedAt = remote.clientUpdatedAt,
                    )
                    val h = SyncHashUtil.templateHash(remote.name, remote.description, remote.defaultTitle, remote.collection, remote.content)
                    repository.upsertSyncState(SyncStateEntity(SyncTarget.CLOUD, SyncEntityType.TEMPLATE, syncId, h, now))
                    downloaded++
                } else if (localTpl != null && localHash != null && remote != null && !remote.deleted) {
                    val remoteHash = remote.contentHash.ifBlank {
                        SyncHashUtil.templateHash(remote.name, remote.description, remote.defaultTitle, remote.collection, remote.content)
                    }
                    when (ThreeWayMerge.decide(localHash, remoteHash, base?.lastSyncedHash)) {
                        MergeAction.NO_OP -> skipped++
                        MergeAction.PUSH_LOCAL -> {
                            writeTemplateDoc(
                                docRef = docRef,
                                existsRemotely = true,
                                name = localTpl.name.take(160).ifEmpty { "Template" },
                                description = localTpl.description.take(500),
                                defaultTitle = localTpl.defaultTitle.take(200),
                                collection = localTpl.collection.take(120).ifEmpty { "Inbox" },
                                content = localTpl.content.take(200_000),
                                contentHash = localHash,
                                deleted = false,
                                clientCreatedAt = localTpl.createdAt.coerceAtLeast(1L),
                                clientUpdatedAt = localTpl.updatedAt.coerceAtLeast(1L),
                                deviceId = deviceId,
                            )
                            repository.upsertSyncState(SyncStateEntity(SyncTarget.CLOUD, SyncEntityType.TEMPLATE, syncId, localHash, now))
                            uploaded++
                        }
                        MergeAction.PULL_REMOTE -> {
                            repository.upsertSyncedTemplate(
                                syncId = syncId,
                                name = remote.name,
                                description = remote.description,
                                defaultTitle = remote.defaultTitle,
                                collection = remote.collection,
                                content = remote.content,
                                createdAt = remote.clientCreatedAt,
                                updatedAt = remote.clientUpdatedAt,
                            )
                            repository.upsertSyncState(SyncStateEntity(SyncTarget.CLOUD, SyncEntityType.TEMPLATE, syncId, remoteHash, now))
                            downloaded++
                        }
                        MergeAction.CONFLICT_KEEP_BOTH -> {
                            repository.createConflictTemplateCopy(
                                name = remote.name,
                                description = remote.description,
                                defaultTitle = remote.defaultTitle,
                                collection = remote.collection,
                                content = remote.content,
                                timestampMs = remote.clientUpdatedAt.takeIf { it > 0L } ?: now,
                            )
                            writeTemplateDoc(
                                docRef = docRef,
                                existsRemotely = true,
                                name = localTpl.name.take(160).ifEmpty { "Template" },
                                description = localTpl.description.take(500),
                                defaultTitle = localTpl.defaultTitle.take(200),
                                collection = localTpl.collection.take(120).ifEmpty { "Inbox" },
                                content = localTpl.content.take(200_000),
                                contentHash = localHash,
                                deleted = false,
                                clientCreatedAt = localTpl.createdAt.coerceAtLeast(1L),
                                clientUpdatedAt = now,
                                deviceId = deviceId,
                            )
                            repository.upsertSyncState(SyncStateEntity(SyncTarget.CLOUD, SyncEntityType.TEMPLATE, syncId, localHash, now))
                            conflicts++
                        }
                    }
                }
            }

            // --- 3. Compressed Chunked Photo Attachments ---
            if (includePhotos) {
                onProgress("Syncing compressed photo chunks…")
                val attPath = "users/$uid/attachments"
                val remoteAttSnap = try {
                    userRef.collection("attachments").get().await()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    handleFirestoreError(e, OperationType.LIST, attPath)
                    throw e
                }
                val remoteAtts = remoteAttSnap.documents.mapNotNull { doc ->
                    val data = doc.data ?: return@mapNotNull null
                    RemoteAttachment(
                        fileKey = doc.id,
                        fileName = (data["fileName"] as? String).orEmpty(),
                        mimeType = (data["mimeType"] as? String).orEmpty().ifEmpty { "image/jpeg" },
                        byteSize = (data["byteSize"] as? Number)?.toInt() ?: 0,
                        chunkCount = (data["chunkCount"] as? Number)?.toInt() ?: 0,
                        contentHash = (data["contentHash"] as? String).orEmpty(),
                        deleted = data["deleted"] as? Boolean ?: false,
                        clientUpdatedAt = (data["clientUpdatedAt"] as? Number)?.toLong() ?: 1L,
                    )
                }.associateBy { it.fileKey }

                val localFiles = attachmentStore.listAllAttachmentFiles().associateBy {
                    SyncHashUtil.firestoreFileKey(it.name)
                }

                // Upload local photos missing remotely
                for ((fileKey, file) in localFiles) {
                    if (fileKey in remoteAtts && remoteAtts[fileKey]?.deleted == false) continue
                    val compressed = attachmentStore.compressForCloudBytes(file.name) ?: continue
                    if (compressed.size > ChunkCodec.MAX_TOTAL_BYTES) {
                        skipped++
                        continue
                    }
                    val chunks = runCatching { ChunkCodec.splitToBase64Chunks(compressed) }.getOrNull() ?: continue
                    val hash = SyncHashUtil.sha256Hex(compressed)
                    val metaRef = userRef.collection("attachments").document(fileKey)

                    for (idx in chunks.indices) {
                        val chunkRef = metaRef.collection("chunks").document(idx.toString())
                        val chunkPayload = mapOf(
                            "index" to idx,
                            "dataBase64" to chunks[idx],
                            "contentHash" to hash,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                        try {
                            chunkRef.set(chunkPayload).await()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            handleFirestoreError(e, OperationType.WRITE, chunkRef.path)
                            throw e
                        }
                    }

                    val existsRemotely = fileKey in remoteAtts
                    writeAttachmentMetaDoc(
                        docRef = metaRef,
                        existsRemotely = existsRemotely,
                        fileName = file.name.take(200),
                        mimeType = "image/jpeg",
                        byteSize = compressed.size,
                        chunkCount = chunks.size,
                        contentHash = hash,
                        deleted = false,
                        clientUpdatedAt = file.lastModified().coerceAtLeast(1L),
                        deviceId = deviceId,
                    )
                    repository.upsertSyncState(
                        SyncStateEntity(SyncTarget.CLOUD, SyncEntityType.ATTACHMENT, file.name, hash, now)
                    )
                    uploaded++
                }

                // Download remote photos missing locally
                for ((fileKey, remote) in remoteAtts) {
                    if (remote.deleted || fileKey in localFiles) continue
                    val safeName = attachmentStore.sanitizeFileName(remote.fileName) ?: continue
                    if (tombstones[SyncEntityType.ATTACHMENT to safeName] != null) continue
                    if (remote.chunkCount <= 0 || remote.chunkCount > ChunkCodec.MAX_CHUNK_COUNT) continue

                    val metaRef = userRef.collection("attachments").document(fileKey)
                    val chunksSnap = try {
                        metaRef.collection("chunks").get().await()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        handleFirestoreError(e, OperationType.LIST, "${metaRef.path}/chunks")
                        continue
                    }
                    val orderedChunks = chunksSnap.documents
                        .mapNotNull { doc ->
                            val idx = (doc.data?.get("index") as? Number)?.toInt() ?: return@mapNotNull null
                            val b64 = doc.data?.get("dataBase64") as? String ?: return@mapNotNull null
                            idx to b64
                        }
                        .sortedBy { it.first }
                        .map { it.second }

                    if (orderedChunks.size != remote.chunkCount) continue
                    val bytes = ChunkCodec.reassembleFromBase64Chunks(orderedChunks, remote.contentHash) ?: continue
                    if (attachmentStore.saveSyncedAttachment(safeName, bytes, overwrite = false)) {
                        repository.upsertSyncState(
                            SyncStateEntity(SyncTarget.CLOUD, SyncEntityType.ATTACHMENT, safeName, remote.contentHash, now)
                        )
                        downloaded++
                    }
                }
            }

            repository.pruneOldTombstones()
            SyncRunSummary(
                target = SyncTarget.CLOUD,
                timestampMs = now,
                uploaded = uploaded,
                downloaded = downloaded,
                deleted = deleted,
                conflictsCreated = conflicts,
                skipped = skipped,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFirestoreException) {
            val message = when {
                e.message?.contains("Quota exceeded", ignoreCase = true) == true ->
                    "Daily cloud quota exceeded. Try again tomorrow."
                e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                    "Cloud access denied. Please sign in again."
                e.code == FirebaseFirestoreException.Code.UNAVAILABLE ->
                    OFFLINE_MARKER
                else -> e.localizedMessage ?: "Cloud backup failed."
            }
            SyncRunSummary(target = SyncTarget.CLOUD, errorMessage = message)
        } catch (e: Exception) {
            SyncRunSummary(
                target = SyncTarget.CLOUD,
                errorMessage = e.localizedMessage ?: "Cloud backup failed.",
            )
        }
    }

    private suspend fun writeNoteDoc(
        docRef: DocumentReference,
        existsRemotely: Boolean,
        title: String,
        collection: String,
        content: String,
        contentHash: String,
        pinned: Boolean,
        deleted: Boolean,
        clientCreatedAt: Long,
        clientUpdatedAt: Long,
        deviceId: String,
    ) {
        try {
            if (existsRemotely) {
                docRef.update(
                    mapOf(
                        "title" to title,
                        "collection" to collection,
                        "content" to content,
                        "contentHash" to contentHash,
                        "pinned" to pinned,
                        "deleted" to deleted,
                        "clientCreatedAt" to clientCreatedAt,
                        "clientUpdatedAt" to clientUpdatedAt,
                        "deviceId" to deviceId,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "title" to title,
                        "collection" to collection,
                        "content" to content,
                        "contentHash" to contentHash,
                        "pinned" to pinned,
                        "deleted" to deleted,
                        "clientCreatedAt" to clientCreatedAt,
                        "clientUpdatedAt" to clientUpdatedAt,
                        "deviceId" to deviceId,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (existsRemotely) OperationType.UPDATE else OperationType.CREATE, docRef.path)
            throw e
        }
    }

    private suspend fun writeTemplateDoc(
        docRef: DocumentReference,
        existsRemotely: Boolean,
        name: String,
        description: String,
        defaultTitle: String,
        collection: String,
        content: String,
        contentHash: String,
        deleted: Boolean,
        clientCreatedAt: Long,
        clientUpdatedAt: Long,
        deviceId: String,
    ) {
        try {
            if (existsRemotely) {
                docRef.update(
                    mapOf(
                        "name" to name,
                        "description" to description,
                        "defaultTitle" to defaultTitle,
                        "collection" to collection,
                        "content" to content,
                        "contentHash" to contentHash,
                        "deleted" to deleted,
                        "clientCreatedAt" to clientCreatedAt,
                        "clientUpdatedAt" to clientUpdatedAt,
                        "deviceId" to deviceId,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "name" to name,
                        "description" to description,
                        "defaultTitle" to defaultTitle,
                        "collection" to collection,
                        "content" to content,
                        "contentHash" to contentHash,
                        "deleted" to deleted,
                        "clientCreatedAt" to clientCreatedAt,
                        "clientUpdatedAt" to clientUpdatedAt,
                        "deviceId" to deviceId,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (existsRemotely) OperationType.UPDATE else OperationType.CREATE, docRef.path)
            throw e
        }
    }

    private suspend fun writeAttachmentMetaDoc(
        docRef: DocumentReference,
        existsRemotely: Boolean,
        fileName: String,
        mimeType: String,
        byteSize: Int,
        chunkCount: Int,
        contentHash: String,
        deleted: Boolean,
        clientUpdatedAt: Long,
        deviceId: String,
    ) {
        try {
            if (existsRemotely) {
                docRef.update(
                    mapOf(
                        "fileName" to fileName,
                        "mimeType" to mimeType,
                        "byteSize" to byteSize,
                        "chunkCount" to chunkCount,
                        "contentHash" to contentHash,
                        "deleted" to deleted,
                        "clientUpdatedAt" to clientUpdatedAt,
                        "deviceId" to deviceId,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "fileName" to fileName,
                        "mimeType" to mimeType,
                        "byteSize" to byteSize,
                        "chunkCount" to chunkCount,
                        "contentHash" to contentHash,
                        "deleted" to deleted,
                        "clientUpdatedAt" to clientUpdatedAt,
                        "deviceId" to deviceId,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (existsRemotely) OperationType.UPDATE else OperationType.CREATE, docRef.path)
            throw e
        }
    }

    private data class RemoteNote(
        val syncId: String,
        val title: String,
        val collection: String,
        val content: String,
        val contentHash: String,
        val pinned: Boolean,
        val deleted: Boolean,
        val clientCreatedAt: Long,
        val clientUpdatedAt: Long,
    )

    private data class RemoteTemplate(
        val syncId: String,
        val name: String,
        val description: String,
        val defaultTitle: String,
        val collection: String,
        val content: String,
        val contentHash: String,
        val deleted: Boolean,
        val clientCreatedAt: Long,
        val clientUpdatedAt: Long,
    )

    private data class RemoteAttachment(
        val fileKey: String,
        val fileName: String,
        val mimeType: String,
        val byteSize: Int,
        val chunkCount: Int,
        val contentHash: String,
        val deleted: Boolean,
        val clientUpdatedAt: Long,
    )

    companion object {
        const val OFFLINE_MARKER = "__WAITING_FOR_NETWORK__"
    }
}
