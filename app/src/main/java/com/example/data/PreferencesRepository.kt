package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import java.io.IOException

private val Context.draftpadDataStore: DataStore<Preferences> by preferencesDataStore(name = "draftpad_prefs")

data class AppPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val editorFontSizeSp: Int = 15,
    val showLineNumbers: Boolean = false,
    val wordWrap: Boolean = true,
    val autoSave: Boolean = true,
    val indentSpaces: Int = 2,
    val showReadingStats: Boolean = true,
    val showCodeLineNumbers: Boolean = true,
    val defaultCollection: String = "Inbox",
    val autoUpdateLinksOnRename: Boolean = true,
    val recentNoteIds: List<String> = emptyList(),
    val recentSearchQueries: List<String> = emptyList(),
    val lastBackupAt: Long = 0L,
    val lastRestoreAt: Long = 0L,
    val backupIncludeManifest: Boolean = true,
    val backupOrganizeByCollection: Boolean = true,
    val backupIncludeTemplates: Boolean = true,
    val backupIncludeAttachments: Boolean = true,
    val cloudAutoSync: Boolean = true,
    val cloudIncludePhotos: Boolean = true,
    val lastCloudSyncAt: Long = 0L,
    val lastCloudSyncSummary: String = "",
    val syncthingTreeUri: String = "",
    val syncthingTreeLabel: String = "",
    val syncthingAutoSync: Boolean = true,
    val syncthingIncludeAttachments: Boolean = true,
    val lastSyncthingSyncAt: Long = 0L,
    val lastSyncthingSyncSummary: String = "",
    val syncDeviceId: String = "",
)

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val EDITOR_FONT_SIZE = intPreferencesKey("editor_font_size_sp")
        val SHOW_LINE_NUMBERS = booleanPreferencesKey("show_line_numbers")
        val WORD_WRAP = booleanPreferencesKey("word_wrap")
        val AUTO_SAVE = booleanPreferencesKey("auto_save")
        val INDENT_SPACES = intPreferencesKey("indent_spaces")
        val SHOW_READING_STATS = booleanPreferencesKey("show_reading_stats")
        val SHOW_CODE_LINE_NUMBERS = booleanPreferencesKey("show_code_line_numbers")
        val DEFAULT_COLLECTION = stringPreferencesKey("default_collection")
        val AUTO_UPDATE_LINKS_ON_RENAME = booleanPreferencesKey("auto_update_links_on_rename")
        val RECENT_NOTE_IDS = stringPreferencesKey("recent_note_ids")
        val RECENT_SEARCH_QUERIES = stringPreferencesKey("recent_search_queries")
        val LAST_BACKUP_AT = longPreferencesKey("last_backup_at")
        val LAST_RESTORE_AT = longPreferencesKey("last_restore_at")
        val BACKUP_INCLUDE_MANIFEST = booleanPreferencesKey("backup_include_manifest")
        val BACKUP_ORGANIZE_BY_COLLECTION = booleanPreferencesKey("backup_organize_by_collection")
        val BACKUP_INCLUDE_TEMPLATES = booleanPreferencesKey("backup_include_templates")
        val BACKUP_INCLUDE_ATTACHMENTS = booleanPreferencesKey("backup_include_attachments")
        val CLOUD_AUTO_SYNC = booleanPreferencesKey("cloud_auto_sync")
        val CLOUD_INCLUDE_PHOTOS = booleanPreferencesKey("cloud_include_photos")
        val LAST_CLOUD_SYNC_AT = longPreferencesKey("last_cloud_sync_at")
        val LAST_CLOUD_SYNC_SUMMARY = stringPreferencesKey("last_cloud_sync_summary")
        val SYNCTHING_TREE_URI = stringPreferencesKey("syncthing_tree_uri")
        val SYNCTHING_TREE_LABEL = stringPreferencesKey("syncthing_tree_label")
        val SYNCTHING_AUTO_SYNC = booleanPreferencesKey("syncthing_auto_sync")
        val SYNCTHING_INCLUDE_ATTACHMENTS = booleanPreferencesKey("syncthing_include_attachments")
        val LAST_SYNCTHING_SYNC_AT = longPreferencesKey("last_syncthing_sync_at")
        val LAST_SYNCTHING_SYNC_SUMMARY = stringPreferencesKey("last_syncthing_sync_summary")
        val SYNC_DEVICE_ID = stringPreferencesKey("sync_device_id")
    }

    val preferences: Flow<AppPreferences> = context.draftpadDataStore.data
        .catch { ex ->
            if (ex is IOException) {
                emit(androidx.datastore.preferences.core.emptyPreferences())
            } else {
                throw ex
            }
        }
        .map { p ->
            val mode = p[Keys.THEME_MODE]?.let { raw ->
                runCatching { ThemeMode.valueOf(raw) }.getOrNull()
            } ?: ThemeMode.SYSTEM
            AppPreferences(
                themeMode = mode,
                dynamicColor = p[Keys.DYNAMIC_COLOR] ?: true,
                editorFontSizeSp = (p[Keys.EDITOR_FONT_SIZE] ?: 15).coerceIn(12, 22),
                showLineNumbers = p[Keys.SHOW_LINE_NUMBERS] ?: false,
                wordWrap = p[Keys.WORD_WRAP] ?: true,
                autoSave = p[Keys.AUTO_SAVE] ?: true,
                indentSpaces = p[Keys.INDENT_SPACES] ?: 2,
                showReadingStats = p[Keys.SHOW_READING_STATS] ?: true,
                showCodeLineNumbers = p[Keys.SHOW_CODE_LINE_NUMBERS] ?: true,
                defaultCollection = p[Keys.DEFAULT_COLLECTION] ?: "Inbox",
                autoUpdateLinksOnRename = p[Keys.AUTO_UPDATE_LINKS_ON_RENAME] ?: true,
                recentNoteIds = p[Keys.RECENT_NOTE_IDS]
                    ?.split('|')
                    ?.filter { it.isNotBlank() }
                    .orEmpty(),
                recentSearchQueries = decodeStringList(p[Keys.RECENT_SEARCH_QUERIES]),
                lastBackupAt = p[Keys.LAST_BACKUP_AT] ?: 0L,
                lastRestoreAt = p[Keys.LAST_RESTORE_AT] ?: 0L,
                backupIncludeManifest = p[Keys.BACKUP_INCLUDE_MANIFEST] ?: true,
                backupOrganizeByCollection = p[Keys.BACKUP_ORGANIZE_BY_COLLECTION] ?: true,
                backupIncludeTemplates = p[Keys.BACKUP_INCLUDE_TEMPLATES] ?: true,
                backupIncludeAttachments = p[Keys.BACKUP_INCLUDE_ATTACHMENTS] ?: true,
                cloudAutoSync = p[Keys.CLOUD_AUTO_SYNC] ?: true,
                cloudIncludePhotos = p[Keys.CLOUD_INCLUDE_PHOTOS] ?: true,
                lastCloudSyncAt = p[Keys.LAST_CLOUD_SYNC_AT] ?: 0L,
                lastCloudSyncSummary = p[Keys.LAST_CLOUD_SYNC_SUMMARY].orEmpty(),
                syncthingTreeUri = p[Keys.SYNCTHING_TREE_URI].orEmpty(),
                syncthingTreeLabel = p[Keys.SYNCTHING_TREE_LABEL].orEmpty(),
                syncthingAutoSync = p[Keys.SYNCTHING_AUTO_SYNC] ?: true,
                syncthingIncludeAttachments = p[Keys.SYNCTHING_INCLUDE_ATTACHMENTS] ?: true,
                lastSyncthingSyncAt = p[Keys.LAST_SYNCTHING_SYNC_AT] ?: 0L,
                lastSyncthingSyncSummary = p[Keys.LAST_SYNCTHING_SYNC_SUMMARY].orEmpty(),
                syncDeviceId = p[Keys.SYNC_DEVICE_ID].orEmpty(),
            )
        }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.draftpadDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        context.draftpadDataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    suspend fun setEditorFontSize(sizeSp: Int) {
        context.draftpadDataStore.edit { it[Keys.EDITOR_FONT_SIZE] = sizeSp.coerceIn(12, 22) }
    }

    suspend fun setShowLineNumbers(show: Boolean) {
        context.draftpadDataStore.edit { it[Keys.SHOW_LINE_NUMBERS] = show }
    }

    suspend fun setWordWrap(wrap: Boolean) {
        context.draftpadDataStore.edit { it[Keys.WORD_WRAP] = wrap }
    }

    suspend fun setAutoSave(enabled: Boolean) {
        context.draftpadDataStore.edit { it[Keys.AUTO_SAVE] = enabled }
    }

    suspend fun setIndentSpaces(spaces: Int) {
        context.draftpadDataStore.edit { it[Keys.INDENT_SPACES] = if (spaces == 4) 4 else 2 }
    }

    suspend fun setShowReadingStats(show: Boolean) {
        context.draftpadDataStore.edit { it[Keys.SHOW_READING_STATS] = show }
    }

    suspend fun setShowCodeLineNumbers(show: Boolean) {
        context.draftpadDataStore.edit { it[Keys.SHOW_CODE_LINE_NUMBERS] = show }
    }

    suspend fun setDefaultCollection(collection: String) {
        context.draftpadDataStore.edit { it[Keys.DEFAULT_COLLECTION] = collection.ifBlank { "Inbox" } }
    }

    suspend fun setAutoUpdateLinksOnRename(enabled: Boolean) {
        context.draftpadDataStore.edit { it[Keys.AUTO_UPDATE_LINKS_ON_RENAME] = enabled }
    }

    suspend fun recordRecentNote(noteId: String) {
        if (noteId.isBlank()) return
        context.draftpadDataStore.edit { p ->
            val current = p[Keys.RECENT_NOTE_IDS]
                ?.split('|')
                ?.filter { it.isNotBlank() && it != noteId }
                .orEmpty()
            val updated = (listOf(noteId) + current).take(12)
            p[Keys.RECENT_NOTE_IDS] = updated.joinToString("|")
        }
    }

    suspend fun recordRecentSearch(query: String) {
        val clean = query.trim()
        if (clean.length < 2) return
        context.draftpadDataStore.edit { p ->
            val current = decodeStringList(p[Keys.RECENT_SEARCH_QUERIES])
                .filterNot { it.equals(clean, ignoreCase = true) }
            val updated = (listOf(clean) + current).take(8)
            p[Keys.RECENT_SEARCH_QUERIES] = encodeStringList(updated)
        }
    }

    suspend fun removeRecentSearch(query: String) {
        context.draftpadDataStore.edit { p ->
            val updated = decodeStringList(p[Keys.RECENT_SEARCH_QUERIES])
                .filterNot { it.equals(query, ignoreCase = true) }
            p[Keys.RECENT_SEARCH_QUERIES] = encodeStringList(updated)
        }
    }

    suspend fun clearRecentSearches() {
        context.draftpadDataStore.edit { p ->
            p.remove(Keys.RECENT_SEARCH_QUERIES)
        }
    }

    suspend fun setLastBackupAt(epochMs: Long) {
        context.draftpadDataStore.edit { p ->
            p[Keys.LAST_BACKUP_AT] = epochMs
        }
    }

    suspend fun setLastRestoreAt(epochMs: Long) {
        context.draftpadDataStore.edit { p ->
            p[Keys.LAST_RESTORE_AT] = epochMs
        }
    }

    suspend fun setBackupIncludeManifest(enabled: Boolean) {
        context.draftpadDataStore.edit { p ->
            p[Keys.BACKUP_INCLUDE_MANIFEST] = enabled
        }
    }

    suspend fun setBackupOrganizeByCollection(enabled: Boolean) {
        context.draftpadDataStore.edit { p ->
            p[Keys.BACKUP_ORGANIZE_BY_COLLECTION] = enabled
        }
    }

    suspend fun setBackupIncludeTemplates(enabled: Boolean) {
        context.draftpadDataStore.edit { p ->
            p[Keys.BACKUP_INCLUDE_TEMPLATES] = enabled
        }
    }

    suspend fun setBackupIncludeAttachments(enabled: Boolean) {
        context.draftpadDataStore.edit { p ->
            p[Keys.BACKUP_INCLUDE_ATTACHMENTS] = enabled
        }
    }

    suspend fun setCloudAutoSync(enabled: Boolean) {
        context.draftpadDataStore.edit { it[Keys.CLOUD_AUTO_SYNC] = enabled }
    }

    suspend fun setCloudIncludePhotos(enabled: Boolean) {
        context.draftpadDataStore.edit { it[Keys.CLOUD_INCLUDE_PHOTOS] = enabled }
    }

    suspend fun setLastCloudSync(epochMs: Long, summary: String) {
        context.draftpadDataStore.edit {
            it[Keys.LAST_CLOUD_SYNC_AT] = epochMs
            it[Keys.LAST_CLOUD_SYNC_SUMMARY] = summary
        }
    }

    suspend fun setSyncthingFolder(uri: String, label: String) {
        context.draftpadDataStore.edit {
            it[Keys.SYNCTHING_TREE_URI] = uri
            it[Keys.SYNCTHING_TREE_LABEL] = label
        }
    }

    suspend fun clearSyncthingFolder() {
        context.draftpadDataStore.edit {
            it.remove(Keys.SYNCTHING_TREE_URI)
            it.remove(Keys.SYNCTHING_TREE_LABEL)
            it.remove(Keys.LAST_SYNCTHING_SYNC_AT)
            it.remove(Keys.LAST_SYNCTHING_SYNC_SUMMARY)
        }
    }

    suspend fun setSyncthingAutoSync(enabled: Boolean) {
        context.draftpadDataStore.edit { it[Keys.SYNCTHING_AUTO_SYNC] = enabled }
    }

    suspend fun setSyncthingIncludeAttachments(enabled: Boolean) {
        context.draftpadDataStore.edit { it[Keys.SYNCTHING_INCLUDE_ATTACHMENTS] = enabled }
    }

    suspend fun setLastSyncthingSync(epochMs: Long, summary: String) {
        context.draftpadDataStore.edit {
            it[Keys.LAST_SYNCTHING_SYNC_AT] = epochMs
            it[Keys.LAST_SYNCTHING_SYNC_SUMMARY] = summary
        }
    }

    suspend fun getOrCreateDeviceId(): String {
        var result = ""
        context.draftpadDataStore.edit { p ->
            val existing = p[Keys.SYNC_DEVICE_ID]
            if (!existing.isNullOrBlank()) {
                result = existing
            } else {
                val created = "dp_${java.util.UUID.randomUUID().toString().replace("-", "").take(16)}"
                p[Keys.SYNC_DEVICE_ID] = created
                result = created
            }
        }
        return result
    }

    private fun decodeStringList(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i).trim()
                    if (v.isNotEmpty()) add(v)
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeStringList(items: List<String>): String {
        val arr = JSONArray()
        items.forEach { arr.put(it) }
        return arr.toString()
    }
}
