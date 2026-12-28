package com.example.sync

import android.util.Base64
import java.security.MessageDigest

enum class SyncPhase {
    IDLE,
    SYNCING,
    UP_TO_DATE,
    WAITING_OFFLINE,
    CONFLICT,
    ERROR,
}

enum class MergeAction {
    NO_OP,
    PUSH_LOCAL,
    PULL_REMOTE,
    CONFLICT_KEEP_BOTH,
}

data class SyncRunSummary(
    val target: String,
    val timestampMs: Long = System.currentTimeMillis(),
    val uploaded: Int = 0,
    val downloaded: Int = 0,
    val deleted: Int = 0,
    val conflictsCreated: Int = 0,
    val skipped: Int = 0,
    val errorMessage: String? = null,
) {
    val isSuccess: Boolean get() = errorMessage == null

    fun toDisplayLine(): String {
        if (errorMessage != null) return errorMessage
        val parts = buildList {
            if (uploaded > 0) add("↑$uploaded sent")
            if (downloaded > 0) add("↓$downloaded received")
            if (deleted > 0) add("$deleted removed")
            if (conflictsCreated > 0) {
                add("$conflictsCreated ${if (conflictsCreated == 1) "conflict kept" else "conflicts kept"}")
            }
        }
        return if (parts.isEmpty()) "Everything up to date" else parts.joinToString(" · ")
    }
}

data class SyncTargetState(
    val phase: SyncPhase = SyncPhase.IDLE,
    val statusText: String = "",
    val progressFraction: Float? = null,
    val lastSummary: SyncRunSummary? = null,
    val pendingConflicts: Int = 0,
)

object SyncHashUtil {
    private val safeIdRegex = Regex("^[a-zA-Z0-9_\\-]{1,128}$")

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val out = StringBuilder(digest.size * 2)
        for (b in digest) {
            val v = b.toInt() and 0xFF
            out.append(HEX_CHARS[v ushr 4])
            out.append(HEX_CHARS[v and 0x0F])
        }
        return out.toString()
    }

    fun sha256Hex(text: String): String = sha256Hex(text.toByteArray(Charsets.UTF_8))

    fun noteHash(title: String, collection: String, content: String, isPinned: Boolean): String =
        sha256Hex("$title\u0000$collection\u0000$isPinned\u0000$content")

    fun templateHash(
        name: String,
        description: String,
        defaultTitle: String,
        collection: String,
        content: String,
    ): String = sha256Hex("$name\u0000$description\u0000$defaultTitle\u0000$collection\u0000$content")

    fun firestoreFileKey(fileName: String): String = sha256Hex(fileName.trim()).take(32)

    fun isSafeFirestoreId(value: String): Boolean = safeIdRegex.matches(value)

    private val HEX_CHARS = "0123456789abcdef".toCharArray()
}

object ThreeWayMerge {
    fun decide(localHash: String, remoteHash: String, baseHash: String?): MergeAction {
        if (localHash == remoteHash) return MergeAction.NO_OP
        if (baseHash.isNullOrBlank()) return MergeAction.CONFLICT_KEEP_BOTH
        val localChanged = localHash != baseHash
        val remoteChanged = remoteHash != baseHash
        return when {
            localChanged && !remoteChanged -> MergeAction.PUSH_LOCAL
            !localChanged && remoteChanged -> MergeAction.PULL_REMOTE
            !localChanged && !remoteChanged -> MergeAction.CONFLICT_KEEP_BOTH
            else -> MergeAction.CONFLICT_KEEP_BOTH
        }
    }
}

object ChunkCodec {
    /** 256 KiB raw slice -> ~349 KB base64 string (comfortably under Firestore 520 KB rule bound & 1 MiB doc limit). */
    const val RAW_CHUNK_SIZE_BYTES: Int = 262_144
    const val MAX_BASE64_CHUNK_LENGTH: Int = 520_000
    const val MAX_CHUNK_COUNT: Int = 50
    const val MAX_TOTAL_BYTES: Int = 15_000_000

    fun splitToBase64Chunks(bytes: ByteArray, chunkSize: Int = RAW_CHUNK_SIZE_BYTES): List<String> {
        require(chunkSize > 0) { "Chunk size must be positive" }
        require(bytes.size <= MAX_TOTAL_BYTES) { "Attachment exceeds maximum cloud sync size" }
        if (bytes.isEmpty()) return emptyList()
        val chunks = mutableListOf<String>()
        var offset = 0
        while (offset < bytes.size) {
            val end = minOf(offset + chunkSize, bytes.size)
            val slice = bytes.copyOfRange(offset, end)
            val encoded = Base64.encodeToString(slice, Base64.NO_WRAP)
            require(encoded.length <= MAX_BASE64_CHUNK_LENGTH) { "Encoded chunk exceeds Firestore size guard" }
            chunks.add(encoded)
            offset = end
        }
        require(chunks.size <= MAX_CHUNK_COUNT) { "Attachment requires too many Firestore chunks" }
        return chunks
    }

    fun reassembleFromBase64Chunks(
        orderedChunks: List<String>,
        expectedSha256: String,
    ): ByteArray? {
        if (orderedChunks.isEmpty()) return null
        val out = java.io.ByteArrayOutputStream()
        for (chunk in orderedChunks) {
            val decoded = runCatching { Base64.decode(chunk, Base64.NO_WRAP) }.getOrNull() ?: return null
            out.write(decoded)
        }
        val combined = out.toByteArray()
        return if (SyncHashUtil.sha256Hex(combined) == expectedSha256) combined else null
    }
}

object SyncthingConflictParser {
    private val conflictPattern = Regex("""^(.*)\.sync-conflict-\d{8}-\d{6}(?:-[A-Za-z0-9]+)?(\.[^.]+)?$""")

    fun isConflictFileName(fileName: String): Boolean = conflictPattern.matches(fileName.trim())

    fun cleanTitleFromFileName(fileName: String): String {
        val base = fileName.trim().substringAfterLast('/').substringAfterLast('\\')
        val match = conflictPattern.matchEntire(base)
        return if (match != null) {
            match.groupValues[1].trim().ifEmpty { base.removeSuffix(".md") }
        } else {
            base.removeSuffix(".markdown").removeSuffix(".md").removeSuffix(".txt").trim().ifEmpty { "Note" }
        }
    }

    fun sanitizeFolderSegment(raw: String, fallback: String): String {
        val cleaned = raw.trim()
            .replace(Regex("""[\\/:*?"<>|\u0000-\u001F]+"""), " ")
            .replace("..", "")
            .trim()
            .trim('.')
            .take(64)
        return cleaned.ifEmpty { fallback }
    }

    fun isSafeRelativePath(path: String): Boolean {
        if (path.isBlank() || path.startsWith("/") || path.startsWith("\\") || path.contains('\u0000')) {
            return false
        }
        val parts = path.split('/', '\\')
        return parts.none { it == ".." || it.isEmpty() }
    }
}
