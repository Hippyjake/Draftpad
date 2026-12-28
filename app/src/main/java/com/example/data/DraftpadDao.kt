package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface DraftpadDao {

    @Query("SELECT * FROM notes ORDER BY isPinned DESC, updatedAt DESC")
    fun observeAllNotes(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes ORDER BY isPinned DESC, updatedAt DESC")
    suspend fun getAllNotesOnce(): List<NoteEntity>

    @Query("SELECT * FROM notes WHERE id = :id LIMIT 1")
    suspend fun getNoteById(id: String): NoteEntity?

    @Query("SELECT * FROM notes WHERE id = :id LIMIT 1")
    fun observeNoteById(id: String): Flow<NoteEntity?>

    @Query("SELECT * FROM notes WHERE titleLower = :titleLower LIMIT 1")
    suspend fun getNoteByTitleLower(titleLower: String): NoteEntity?

    @Query("SELECT COUNT(*) FROM notes")
    suspend fun countNotes(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNote(note: NoteEntity)

    @Update
    suspend fun updateNote(note: NoteEntity)

    @Query("DELETE FROM notes WHERE id = :id")
    suspend fun deleteNoteById(id: String)

    // Wiki Links
    @Query("SELECT * FROM wiki_links")
    fun observeAllLinks(): Flow<List<WikiLinkEntity>>

    @Query("SELECT * FROM wiki_links")
    suspend fun getAllLinksOnce(): List<WikiLinkEntity>

    @Query("SELECT * FROM wiki_links WHERE sourceDocId = :docId")
    fun observeOutgoingLinks(docId: String): Flow<List<WikiLinkEntity>>

    @Query("SELECT * FROM wiki_links WHERE sourceDocId = :docId")
    suspend fun getOutgoingLinksOnce(docId: String): List<WikiLinkEntity>

    @Query("SELECT * FROM wiki_links WHERE resolvedTargetDocId = :docId OR targetTitleLower = :titleLower")
    fun observeBacklinks(docId: String, titleLower: String): Flow<List<WikiLinkEntity>>

    @Query("DELETE FROM wiki_links WHERE sourceDocId = :docId")
    suspend fun deleteLinksForDoc(docId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLinks(links: List<WikiLinkEntity>)

    @Query("UPDATE wiki_links SET resolvedTargetDocId = :targetDocId WHERE targetTitleLower = :titleLower")
    suspend fun resolveLinksForTitle(titleLower: String, targetDocId: String)

    @Query("UPDATE wiki_links SET resolvedTargetDocId = NULL WHERE resolvedTargetDocId = :deletedDocId")
    suspend fun unresolveLinksToDoc(deletedDocId: String)

    // Tags
    @Query("SELECT * FROM note_tags")
    fun observeAllNoteTags(): Flow<List<NoteTagEntity>>

    @Query("SELECT * FROM note_tags WHERE docId = :docId")
    suspend fun getTagsForDoc(docId: String): List<NoteTagEntity>

    @Query("DELETE FROM note_tags WHERE docId = :docId")
    suspend fun deleteTagsForDoc(docId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTags(tags: List<NoteTagEntity>)

    // Full-Text Search (FTS4)
    @Insert
    suspend fun insertFts(entry: NoteFtsEntity)

    @Query("DELETE FROM notes_fts WHERE noteId = :noteId")
    suspend fun deleteFtsByNoteId(noteId: String)

    @Query("SELECT COUNT(*) FROM notes_fts")
    suspend fun countFts(): Int

    @Query("SELECT noteId FROM notes_fts")
    suspend fun getAllFtsNoteIds(): List<String>

    @Query("SELECT * FROM notes_fts")
    suspend fun getAllFtsEntries(): List<NoteFtsEntity>

    @Query("SELECT * FROM notes_fts WHERE noteId IN (:noteIds)")
    suspend fun getFtsEntriesByNoteIds(noteIds: List<String>): List<NoteFtsEntity>

    @Query("SELECT DISTINCT noteId FROM notes_fts WHERE notes_fts MATCH :ftsQuery")
    suspend fun searchFtsNoteIds(ftsQuery: String): List<String>

    // Custom Note Templates
    @Query("SELECT * FROM note_templates ORDER BY updatedAt DESC, name ASC")
    fun observeAllTemplates(): Flow<List<CustomTemplateEntity>>

    @Query("SELECT * FROM note_templates ORDER BY updatedAt DESC, name ASC")
    suspend fun getAllTemplatesOnce(): List<CustomTemplateEntity>

    @Query("SELECT * FROM note_templates WHERE id = :id LIMIT 1")
    suspend fun getTemplateById(id: String): CustomTemplateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTemplate(template: CustomTemplateEntity)

    @Query("DELETE FROM note_templates WHERE id = :id")
    suspend fun deleteTemplateById(id: String)

    // Note Tasks Index
    @Query("SELECT * FROM note_tasks ORDER BY isDone ASC, noteId ASC, lineIndex ASC")
    fun observeAllTasks(): Flow<List<NoteTaskEntity>>

    @Query("SELECT * FROM note_tasks WHERE noteId = :noteId ORDER BY lineIndex ASC")
    suspend fun getTasksForDoc(noteId: String): List<NoteTaskEntity>

    @Query("DELETE FROM note_tasks WHERE noteId = :noteId")
    suspend fun deleteTasksForDoc(noteId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTasks(tasks: List<NoteTaskEntity>)

    // Sync Metadata & Tombstones
    @Query("SELECT * FROM notes WHERE syncId = :syncId LIMIT 1")
    suspend fun getNoteBySyncId(syncId: String): NoteEntity?

    @Query("SELECT * FROM note_templates WHERE syncId = :syncId LIMIT 1")
    suspend fun getTemplateBySyncId(syncId: String): CustomTemplateEntity?

    @Query("SELECT * FROM sync_state WHERE target = :target")
    suspend fun getSyncStatesForTarget(target: String): List<SyncStateEntity>

    @Query("SELECT * FROM sync_state WHERE target = :target AND entityType = :entityType AND syncId = :syncId LIMIT 1")
    suspend fun getSyncState(target: String, entityType: String, syncId: String): SyncStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSyncState(state: SyncStateEntity)

    @Query("DELETE FROM sync_state WHERE target = :target AND entityType = :entityType AND syncId = :syncId")
    suspend fun deleteSyncState(target: String, entityType: String, syncId: String)

    @Query("SELECT * FROM sync_tombstones")
    suspend fun getAllTombstones(): List<SyncTombstoneEntity>

    @Query("SELECT * FROM sync_tombstones WHERE entityType = :entityType")
    suspend fun getTombstonesByType(entityType: String): List<SyncTombstoneEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTombstone(tombstone: SyncTombstoneEntity)

    @Query("DELETE FROM sync_tombstones WHERE entityType = :entityType AND syncId = :syncId")
    suspend fun deleteTombstone(entityType: String, syncId: String)

    @Query("DELETE FROM sync_tombstones WHERE deletedAt < :cutoffMs")
    suspend fun pruneTombstonesBefore(cutoffMs: Long)
}

