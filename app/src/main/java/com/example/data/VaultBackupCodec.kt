package com.example.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class VaultNoteRecord(
    val title: String,
    val collection: String,
    val content: String,
    val isPinned: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

data class VaultNoteMeta(
    val title: String,
    val collection: String,
    val isPinned: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
    val relativePath: String,
)

data class VaultTemplateRecord(
    val name: String,
    val description: String = "",
    val defaultTitle: String = "Untitled Note",
    val collection: String = "Inbox",
    val content: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

data class VaultTemplateMeta(
    val name: String,
    val description: String,
    val defaultTitle: String,
    val collection: String,
    val createdAt: Long,
    val updatedAt: Long,
    val relativePath: String,
)

data class VaultAttachmentRecord(
    val fileName: String,
    val bytes: ByteArray,
    val updatedAt: Long = System.currentTimeMillis(),
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is VaultAttachmentRecord) return false
        return fileName == other.fileName && updatedAt == other.updatedAt && bytes.contentEquals(other.bytes)
    }

    override fun hashCode(): Int {
        var result = fileName.hashCode()
        result = 31 * result + bytes.contentHashCode()
        result = 31 * result + updatedAt.hashCode()
        return result
    }
}

data class VaultExportOptions(
    val includeManifest: Boolean = true,
    val organizeByCollection: Boolean = true,
    val includeTemplates: Boolean = true,
    val includeAttachments: Boolean = true,
)

data class VaultExportCounts(
    val noteCount: Int,
    val templateCount: Int,
    val attachmentCount: Int,
)

data class VaultArchivePreview(
    val sourceName: String,
    val notes: List<VaultNoteRecord>,
    val hasManifest: Boolean,
    val collections: Set<String>,
    val skippedNonMarkdown: Int = 0,
    val rejectedUnsafeEntries: Int = 0,
    val templates: List<VaultTemplateRecord> = emptyList(),
    val attachments: List<VaultAttachmentRecord> = emptyList(),
    val schemaVersion: Int = 1,
)

enum class ConflictPolicy(val label: String, val description: String) {
    SKIP("Skip duplicates", "Keep existing items untouched and add only new ones."),
    KEEP_BOTH("Keep both", "Import duplicates as new copies with a numeric suffix."),
    REPLACE("Replace existing", "Overwrite matching items with the backup version."),
}

data class TemplateRestoreSummary(
    val addedCount: Int,
    val replacedCount: Int,
    val skippedCount: Int,
)

data class RestoreSummary(
    val addedCount: Int,
    val replacedCount: Int,
    val skippedCount: Int,
    val templatesAddedCount: Int = 0,
    val templatesReplacedCount: Int = 0,
    val templatesSkippedCount: Int = 0,
    val attachmentsAddedCount: Int = 0,
    val attachmentsSkippedCount: Int = 0,
) {
    val totalProcessed: Int get() = addedCount + replacedCount + skippedCount
}

private data class DecodedManifest(
    val schemaVersion: Int,
    val notes: List<VaultNoteMeta>,
    val templates: List<VaultTemplateMeta>,
)

object VaultBackupCodec {

    const val MANIFEST_FILE_NAME = "draftpad_manifest.json"
    const val TEMPLATES_FOLDER = "_templates"
    const val ATTACHMENTS_FOLDER = "_attachments"
    const val SCHEMA_VERSION = 2

    private const val MAX_ENTRIES = 3_000
    private const val MAX_SINGLE_NOTE_BYTES = 2 * 1024 * 1024 // 2 MB
    private const val MAX_SINGLE_ATTACHMENT_BYTES = 10 * 1024 * 1024 // 10 MB
    private const val MAX_TOTAL_BYTES = 128 * 1024 * 1024 // 128 MB

    private val allowedExtensions = setOf("md", "markdown", "txt")
    private val allowedImageExtensions = setOf("jpg", "jpeg", "png", "webp")

    fun defaultBackupFileName(epochMs: Long = System.currentTimeMillis()): String {
        val dateStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(epochMs))
        return "Draftpad_Backup_$dateStr.zip"
    }

    fun writeVaultZip(
        output: OutputStream,
        notes: List<VaultNoteRecord>,
        options: VaultExportOptions = VaultExportOptions(),
        appVersion: String = "4.0",
        exportedAt: Long = System.currentTimeMillis(),
        templates: List<VaultTemplateRecord> = emptyList(),
        attachments: List<VaultAttachmentRecord> = emptyList(),
    ): Int = writeVaultZipDetailed(
        output = output,
        notes = notes,
        options = options,
        appVersion = appVersion,
        exportedAt = exportedAt,
        templates = templates,
        attachments = attachments,
    ).noteCount

    fun writeVaultZipDetailed(
        output: OutputStream,
        notes: List<VaultNoteRecord>,
        options: VaultExportOptions = VaultExportOptions(),
        appVersion: String = "4.0",
        exportedAt: Long = System.currentTimeMillis(),
        templates: List<VaultTemplateRecord> = emptyList(),
        attachments: List<VaultAttachmentRecord> = emptyList(),
    ): VaultExportCounts {
        val usedPaths = mutableSetOf<String>()
        val manifestNotes = mutableListOf<VaultNoteMeta>()
        val manifestTemplates = mutableListOf<VaultTemplateMeta>()
        var attachmentCount = 0

        ZipOutputStream(BufferedOutputStream(output)).use { zip ->
            for (note in notes) {
                val safeCol = sanitizeSegment(note.collection).ifEmpty { "Inbox" }
                val baseName = sanitizeSegment(note.title).ifEmpty { "Untitled_Note" }
                val rawPath = if (options.organizeByCollection) {
                    "$safeCol/$baseName.md"
                } else {
                    "$baseName.md"
                }
                val uniquePath = ensureUniquePath(rawPath, usedPaths)
                usedPaths.add(uniquePath.lowercase(Locale.ROOT))

                val bytes = note.content.toByteArray(Charsets.UTF_8)
                val entry = ZipEntry(uniquePath).apply {
                    time = note.updatedAt.coerceAtLeast(0L)
                }
                zip.putNextEntry(entry)
                zip.write(bytes)
                zip.closeEntry()

                manifestNotes.add(
                    VaultNoteMeta(
                        title = note.title.trim().ifEmpty { "Untitled Note" },
                        collection = note.collection.trim().ifEmpty { "Inbox" },
                        isPinned = note.isPinned,
                        createdAt = note.createdAt,
                        updatedAt = note.updatedAt,
                        relativePath = uniquePath,
                    )
                )
            }

            if (options.includeTemplates) {
                for (template in templates) {
                    val safeName = sanitizeSegment(template.name).ifEmpty { "Custom_Template" }
                    val rawPath = "$TEMPLATES_FOLDER/$safeName.md"
                    val uniquePath = ensureUniquePath(rawPath, usedPaths)
                    usedPaths.add(uniquePath.lowercase(Locale.ROOT))

                    val bytes = template.content.toByteArray(Charsets.UTF_8)
                    val entry = ZipEntry(uniquePath).apply {
                        time = template.updatedAt.coerceAtLeast(0L)
                    }
                    zip.putNextEntry(entry)
                    zip.write(bytes)
                    zip.closeEntry()

                    manifestTemplates.add(
                        VaultTemplateMeta(
                            name = template.name.trim().ifEmpty { "Custom Template" },
                            description = template.description.trim(),
                            defaultTitle = template.defaultTitle.trim().ifEmpty { template.name.trim().ifEmpty { "Untitled Note" } },
                            collection = template.collection.trim().ifEmpty { "Inbox" },
                            createdAt = template.createdAt,
                            updatedAt = template.updatedAt,
                            relativePath = uniquePath,
                        )
                    )
                }
            }

            if (options.includeAttachments) {
                for (attachment in attachments) {
                    val safeBase = sanitizeAttachmentFileName(attachment.fileName) ?: continue
                    val path = "$ATTACHMENTS_FOLDER/$safeBase"
                    if (path.lowercase(Locale.ROOT) in usedPaths) continue
                    usedPaths.add(path.lowercase(Locale.ROOT))

                    val entry = ZipEntry(path).apply {
                        time = attachment.updatedAt.coerceAtLeast(0L)
                    }
                    zip.putNextEntry(entry)
                    zip.write(attachment.bytes)
                    zip.closeEntry()
                    attachmentCount++
                }
            }

            if (options.includeManifest) {
                val manifestJson = encodeManifest(
                    notes = manifestNotes,
                    templates = manifestTemplates,
                    attachmentCount = attachmentCount,
                    appVersion = appVersion,
                    exportedAt = exportedAt,
                )
                val entry = ZipEntry(MANIFEST_FILE_NAME).apply {
                    time = exportedAt.coerceAtLeast(0L)
                }
                zip.putNextEntry(entry)
                zip.write(manifestJson.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            zip.finish()
        }
        return VaultExportCounts(
            noteCount = manifestNotes.size,
            templateCount = manifestTemplates.size,
            attachmentCount = attachmentCount,
        )
    }

    fun readVaultZip(
        input: InputStream,
        sourceName: String = "Backup.zip",
    ): VaultArchivePreview {
        val rawNoteFiles = linkedMapOf<String, String>()
        val rawTemplateFiles = linkedMapOf<String, String>()
        val rawAttachments = mutableListOf<VaultAttachmentRecord>()
        var manifestText: String? = null
        var entryCount = 0
        var totalBytes = 0L
        var skippedNonMarkdown = 0
        var rejectedUnsafe = 0

        ZipInputStream(BufferedInputStream(input)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entryCount++
                if (entryCount > MAX_ENTRIES) {
                    throw IllegalArgumentException("Backup archive exceeds the maximum limit of $MAX_ENTRIES entries.")
                }
                val rawName = entry.name
                if (entry.isDirectory) {
                    zip.closeEntry()
                    continue
                }
                val normalized = normalizeSafePath(rawName)
                if (normalized == null) {
                    rejectedUnsafe++
                    zip.closeEntry()
                    continue
                }
                if (isSystemJunk(normalized)) {
                    zip.closeEntry()
                    continue
                }

                val isManifest = normalized.equals(MANIFEST_FILE_NAME, ignoreCase = true)
                val isTemplateEntry = normalized.startsWith("$TEMPLATES_FOLDER/", ignoreCase = true)
                val isAttachmentEntry = normalized.startsWith("$ATTACHMENTS_FOLDER/", ignoreCase = true)
                val ext = normalized.substringAfterLast('.', "").lowercase(Locale.ROOT)

                when {
                    isManifest -> {
                        val bytes = readBoundedBytes(zip, MAX_SINGLE_NOTE_BYTES)
                        totalBytes += bytes.size
                        checkTotalSize(totalBytes)
                        manifestText = bytes.toString(Charsets.UTF_8)
                    }
                    isAttachmentEntry -> {
                        val fileNameOnly = normalized.substringAfterLast('/')
                        val safeBase = sanitizeAttachmentFileName(fileNameOnly)
                        if (safeBase == null || ext !in allowedImageExtensions) {
                            skippedNonMarkdown++
                        } else {
                            val bytes = readBoundedBytes(zip, MAX_SINGLE_ATTACHMENT_BYTES)
                            totalBytes += bytes.size
                            checkTotalSize(totalBytes)
                            rawAttachments.add(
                                VaultAttachmentRecord(
                                    fileName = safeBase,
                                    bytes = bytes,
                                    updatedAt = entry.time.takeIf { it > 0L } ?: System.currentTimeMillis(),
                                )
                            )
                        }
                    }
                    isTemplateEntry -> {
                        if (ext !in allowedExtensions) {
                            skippedNonMarkdown++
                        } else {
                            val bytes = readBoundedBytes(zip, MAX_SINGLE_NOTE_BYTES)
                            totalBytes += bytes.size
                            checkTotalSize(totalBytes)
                            rawTemplateFiles[normalized] = bytes.toString(Charsets.UTF_8)
                        }
                    }
                    ext in allowedExtensions -> {
                        val bytes = readBoundedBytes(zip, MAX_SINGLE_NOTE_BYTES)
                        totalBytes += bytes.size
                        checkTotalSize(totalBytes)
                        rawNoteFiles[normalized] = bytes.toString(Charsets.UTF_8)
                    }
                    else -> {
                        skippedNonMarkdown++
                    }
                }
                zip.closeEntry()
            }
        }

        val decodedManifest = if (!manifestText.isNullOrBlank()) {
            decodeManifest(manifestText)
        } else {
            DecodedManifest(schemaVersion = 1, notes = emptyList(), templates = emptyList())
        }
        val notesManifestByPath = decodedManifest.notes.associateBy { it.relativePath.lowercase(Locale.ROOT) }
        val templatesManifestByPath = decodedManifest.templates.associateBy { it.relativePath.lowercase(Locale.ROOT) }

        val notes = rawNoteFiles.map { (path, content) ->
            val meta = notesManifestByPath[path.lowercase(Locale.ROOT)]
            val derivedCollection = path.substringBeforeLast('/', missingDelimiterValue = "")
                .substringAfterLast('/')
                .replace('_', ' ')
                .trim()
                .ifEmpty { "Inbox" }
            val fileNameOnly = path.substringAfterLast('/')
            val derivedTitle = fileNameOnly
                .substringBeforeLast('.')
                .replace('_', ' ')
                .trim()
                .ifEmpty { "Imported Note" }

            VaultNoteRecord(
                title = meta?.title?.trim().takeUnless { it.isNullOrEmpty() } ?: derivedTitle,
                collection = meta?.collection?.trim().takeUnless { it.isNullOrEmpty() } ?: derivedCollection,
                content = content,
                isPinned = meta?.isPinned ?: false,
                createdAt = meta?.createdAt ?: System.currentTimeMillis(),
                updatedAt = meta?.updatedAt ?: System.currentTimeMillis(),
            )
        }

        val templates = rawTemplateFiles.map { (path, content) ->
            val meta = templatesManifestByPath[path.lowercase(Locale.ROOT)]
            val fileNameOnly = path.substringAfterLast('/')
            val derivedName = fileNameOnly
                .substringBeforeLast('.')
                .replace('_', ' ')
                .trim()
                .ifEmpty { "Imported Template" }
            val now = System.currentTimeMillis()
            val resolvedName = meta?.name?.trim().takeUnless { it.isNullOrEmpty() } ?: derivedName
            VaultTemplateRecord(
                name = resolvedName,
                description = meta?.description?.trim().orEmpty(),
                defaultTitle = meta?.defaultTitle?.trim().takeUnless { it.isNullOrEmpty() } ?: resolvedName,
                collection = meta?.collection?.trim().takeUnless { it.isNullOrEmpty() } ?: "Inbox",
                content = content,
                createdAt = meta?.createdAt ?: now,
                updatedAt = meta?.updatedAt ?: now,
            )
        }

        val collections = notes.map { it.collection }.toCollection(linkedSetOf())
        return VaultArchivePreview(
            sourceName = sourceName,
            notes = notes,
            hasManifest = decodedManifest.notes.isNotEmpty() || decodedManifest.templates.isNotEmpty(),
            collections = collections,
            skippedNonMarkdown = skippedNonMarkdown,
            rejectedUnsafeEntries = rejectedUnsafe,
            templates = templates,
            attachments = rawAttachments,
            schemaVersion = decodedManifest.schemaVersion,
        )
    }

    private fun checkTotalSize(totalBytes: Long) {
        if (totalBytes > MAX_TOTAL_BYTES) {
            throw IllegalArgumentException("Backup archive exceeds the maximum supported uncompressed size.")
        }
    }

    internal fun normalizeSafePath(raw: String): String? {
        if (raw.contains('\u0000')) return null
        val unified = raw.replace('\\', '/').trim()
        if (unified.isEmpty()) return null
        if (unified.startsWith("/") || Regex("""^[a-zA-Z]:""").containsMatchIn(unified)) return null
        val parts = unified.split('/').filter { it.isNotEmpty() && it != "." }
        if (parts.isEmpty() || parts.any { it == ".." }) return null
        return parts.joinToString("/")
    }

    private fun isSystemJunk(normalizedPath: String): Boolean {
        val segments = normalizedPath.split('/')
        if (segments.any { it.equals("__MACOSX", ignoreCase = true) }) return true
        val fileName = segments.last()
        return fileName.startsWith(".") || fileName.equals("Thumbs.db", ignoreCase = true)
    }

    internal fun sanitizeSegment(raw: String): String =
        raw.trim()
            .replace(Regex("""[\\/:*?"<>|\u0000-\u001F]+"""), "_")
            .replace(Regex("""\s+"""), "_")
            .trim('_', '.', ' ')
            .take(56)

    internal fun sanitizeAttachmentFileName(raw: String): String? {
        val trimmed = raw.trim().substringAfterLast('/').substringAfterLast('\\')
        if (trimmed.isEmpty() || trimmed.contains("..") || trimmed.contains('\u0000')) return null
        val cleaned = trimmed.replace(Regex("""[^A-Za-z0-9._-]+"""), "_")
        val ext = cleaned.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return if (ext in allowedImageExtensions) cleaned else null
    }

    private fun ensureUniquePath(rawPath: String, usedLower: Set<String>): String {
        if (rawPath.lowercase(Locale.ROOT) !in usedLower) return rawPath
        val base = rawPath.substringBeforeLast('.')
        val ext = rawPath.substringAfterLast('.', "md")
        var n = 2
        while ("${base}_$n.$ext".lowercase(Locale.ROOT) in usedLower) {
            n++
        }
        return "${base}_$n.$ext"
    }

    private fun readBoundedBytes(stream: InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        var total = 0
        while (true) {
            val read = stream.read(buffer)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                throw IllegalArgumentException("A single file inside the archive exceeds the $maxBytes byte limit.")
            }
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun encodeManifest(
        notes: List<VaultNoteMeta>,
        templates: List<VaultTemplateMeta>,
        attachmentCount: Int,
        appVersion: String,
        exportedAt: Long,
    ): String {
        val notesArr = JSONArray()
        for (m in notes) {
            notesArr.put(
                JSONObject()
                    .put("title", m.title)
                    .put("collection", m.collection)
                    .put("isPinned", m.isPinned)
                    .put("createdAt", m.createdAt)
                    .put("updatedAt", m.updatedAt)
                    .put("relativePath", m.relativePath)
            )
        }
        val templatesArr = JSONArray()
        for (t in templates) {
            templatesArr.put(
                JSONObject()
                    .put("name", t.name)
                    .put("description", t.description)
                    .put("defaultTitle", t.defaultTitle)
                    .put("collection", t.collection)
                    .put("createdAt", t.createdAt)
                    .put("updatedAt", t.updatedAt)
                    .put("relativePath", t.relativePath)
            )
        }
        return JSONObject()
            .put("schemaVersion", SCHEMA_VERSION)
            .put("app", "Draftpad")
            .put("appVersion", appVersion)
            .put("exportedAt", exportedAt)
            .put("noteCount", notes.size)
            .put("templateCount", templates.size)
            .put("attachmentCount", attachmentCount)
            .put("notes", notesArr)
            .put("templates", templatesArr)
            .toString(2)
    }

    private fun decodeManifest(rawJson: String): DecodedManifest = runCatching {
        val root = JSONObject(rawJson)
        val schemaVersion = root.optInt("schemaVersion", 1).coerceAtLeast(1)

        val notesArr = root.optJSONArray("notes")
        val notes = if (notesArr != null) {
            buildList {
                for (i in 0 until notesArr.length()) {
                    val obj = notesArr.optJSONObject(i) ?: continue
                    val rawPath = obj.optString("relativePath")
                    val safePath = normalizeSafePath(rawPath) ?: continue
                    add(
                        VaultNoteMeta(
                            title = obj.optString("title"),
                            collection = obj.optString("collection", "Inbox"),
                            isPinned = obj.optBoolean("isPinned", false),
                            createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                            updatedAt = obj.optLong("updatedAt", System.currentTimeMillis()),
                            relativePath = safePath,
                        )
                    )
                }
            }
        } else {
            emptyList()
        }

        val templatesArr = root.optJSONArray("templates")
        val templates = if (templatesArr != null) {
            buildList {
                for (i in 0 until templatesArr.length()) {
                    val obj = templatesArr.optJSONObject(i) ?: continue
                    val rawPath = obj.optString("relativePath")
                    val safePath = normalizeSafePath(rawPath) ?: continue
                    val now = System.currentTimeMillis()
                    add(
                        VaultTemplateMeta(
                            name = obj.optString("name"),
                            description = obj.optString("description", ""),
                            defaultTitle = obj.optString("defaultTitle", ""),
                            collection = obj.optString("collection", "Inbox"),
                            createdAt = obj.optLong("createdAt", now),
                            updatedAt = obj.optLong("updatedAt", now),
                            relativePath = safePath,
                        )
                    )
                }
            }
        } else {
            emptyList()
        }

        DecodedManifest(
            schemaVersion = schemaVersion,
            notes = notes,
            templates = templates,
        )
    }.getOrDefault(DecodedManifest(schemaVersion = 1, notes = emptyList(), templates = emptyList()))
}
