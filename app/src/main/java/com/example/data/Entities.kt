package com.example.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.PrimaryKey

object SourceType {
    const val INTERNAL = "INTERNAL"
    const val LINKED_DEVICE = "LINKED_DEVICE"
}

@Fts4
@Entity(tableName = "notes_fts")
data class NoteFtsEntity(
    val noteId: String,
    val title: String,
    val body: String,
    val collection: String,
    val tags: String,
)

@Entity(
    tableName = "notes",
    indices = [
        Index(value = ["titleLower"]),
        Index(value = ["collection"]),
        Index(value = ["updatedAt"]),
    ],
)
data class NoteEntity(
    @PrimaryKey val id: String,
    val title: String,
    val titleLower: String,
    val fileName: String,
    val collection: String = "Inbox",
    val externalUri: String? = null,
    val sourceType: String = SourceType.INTERNAL,
    val isPinned: Boolean = false,
    val snippet: String = "",
    val wordCount: Int = 0,
    val charCount: Int = 0,
    val taskTotal: Int = 0,
    val taskDone: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val syncId: String = "",
    val isConflictCopy: Boolean = false,
)

@Entity(
    tableName = "wiki_links",
    primaryKeys = ["id"],
    foreignKeys = [
        ForeignKey(
            entity = NoteEntity::class,
            parentColumns = ["id"],
            childColumns = ["sourceDocId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["sourceDocId"]),
        Index(value = ["targetTitleLower"]),
        Index(value = ["resolvedTargetDocId"]),
    ],
)
data class WikiLinkEntity(
    val id: String,
    val sourceDocId: String,
    val targetTitleRaw: String,
    val targetTitleLower: String,
    val resolvedTargetDocId: String?,
    val snippet: String,
)

@Entity(
    tableName = "note_tags",
    primaryKeys = ["docId", "tagPath"],
    foreignKeys = [
        ForeignKey(
            entity = NoteEntity::class,
            parentColumns = ["id"],
            childColumns = ["docId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["docId"]),
        Index(value = ["tagPath"]),
    ],
)
data class NoteTagEntity(
    val docId: String,
    val tagPath: String,
)

data class BacklinkItem(
    val sourceDocId: String,
    val sourceTitle: String,
    val collection: String,
    val snippet: String,
)

data class OutgoingLinkItem(
    val targetTitle: String,
    val resolvedDocId: String?,
    val snippet: String,
)

data class UnlinkedMention(
    val sourceDocId: String,
    val sourceTitle: String,
    val collection: String,
    val snippet: String,
)

data class TagCount(
    val tagPath: String,
    val count: Int,
)

data class NoteWithStats(
    val note: NoteEntity,
    val backlinkCount: Int,
    val outgoingCount: Int,
    val tags: List<String>,
)

@Entity(
    tableName = "note_templates",
    indices = [
        Index(value = ["updatedAt"]),
    ],
)
data class CustomTemplateEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String = "",
    val defaultTitle: String = "Untitled Note",
    val collection: String = "Inbox",
    val content: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val syncId: String = "",
    val isConflictCopy: Boolean = false,
)

@Entity(
    tableName = "note_tasks",
    primaryKeys = ["id"],
    foreignKeys = [
        ForeignKey(
            entity = NoteEntity::class,
            parentColumns = ["id"],
            childColumns = ["noteId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["noteId"]),
        Index(value = ["isDone"]),
    ],
)
data class NoteTaskEntity(
    val id: String,
    val noteId: String,
    val lineIndex: Int,
    val text: String,
    val isDone: Boolean,
    val indentLevel: Int = 0,
)

data class TaskWithNote(
    val id: String,
    val noteId: String,
    val noteTitle: String,
    val collection: String,
    val lineIndex: Int,
    val text: String,
    val isDone: Boolean,
    val indentLevel: Int,
)

object SyncTarget {
    const val CLOUD = "cloud"
    const val SYNCTHING = "syncthing"
}

object SyncEntityType {
    const val NOTE = "note"
    const val TEMPLATE = "template"
    const val ATTACHMENT = "attachment"
}

@Entity(
    tableName = "sync_state",
    primaryKeys = ["target", "entityType", "syncId"],
)
data class SyncStateEntity(
    val target: String,
    val entityType: String,
    val syncId: String,
    val lastSyncedHash: String,
    val lastSyncedAt: Long,
    val remotePath: String = "",
)

@Entity(
    tableName = "sync_tombstones",
    primaryKeys = ["entityType", "syncId"],
)
data class SyncTombstoneEntity(
    val entityType: String,
    val syncId: String,
    val deletedAt: Long,
    val extraKey: String = "",
)
