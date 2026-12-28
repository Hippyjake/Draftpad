package com.example.data

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.LruCache
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

class AttachmentStore(private val context: Context) {

    private val attachmentsDir: File = File(context.filesDir, "attachments").apply { mkdirs() }
    private val cameraTempDir: File = File(context.cacheDir, "camera").apply { mkdirs() }

    private val maxCacheBytes = 24 * 1024 * 1024 // 24 MB decoded thumbnail cache
    private val bitmapCache = object : LruCache<String, Bitmap>(maxCacheBytes) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version.asStateFlow()

    fun createCameraCaptureTarget(): Pair<File, Uri> {
        val fileName = "capture_${UUID.randomUUID().toString().take(8)}.jpg"
        val file = File(cameraTempDir, fileName)
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        return file to uri
    }

    suspend fun importFromUri(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error("Could not read selected image.")
            val orientation = runCatching {
                context.contentResolver.openInputStream(uri)?.use {
                    ExifInterface(it).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL,
                    )
                } ?: ExifInterface.ORIENTATION_NORMAL
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

            compressAndSaveBytes(rawBytes, orientation)
        }
    }

    suspend fun importFromFile(tempFile: File): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (!tempFile.exists() || tempFile.length() == 0L) {
                error("Captured photo was empty.")
            }
            val orientation = runCatching {
                ExifInterface(tempFile.absolutePath).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
            val rawBytes = tempFile.readBytes()
            val savedName = compressAndSaveBytes(rawBytes, orientation)
            tempFile.delete()
            savedName
        }
    }

    private fun compressAndSaveBytes(rawBytes: ByteArray, orientation: Int): String {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
        val srcW = bounds.outWidth
        val srcH = bounds.outHeight
        if (srcW <= 0 || srcH <= 0) {
            error("Selected file is not a valid image.")
        }

        val maxEdge = 1600
        var sample = 1
        while (max(srcW / sample, srcH / sample) > maxEdge * 2) {
            sample *= 2
        }

        val decoded = BitmapFactory.decodeByteArray(
            rawBytes,
            0,
            rawBytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample },
        ) ?: error("Unable to decode image.")

        val rotated = applyExifOrientation(decoded, orientation)
        val scaled = scaleDownIfNeeded(rotated, maxEdge)

        val datePart = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val fileName = "photo_${datePart}_${UUID.randomUUID().toString().take(4)}.jpg"
        val target = File(attachmentsDir, fileName)
        FileOutputStream(target).use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)
        }
        if (scaled !== rotated) scaled.recycle()
        if (rotated !== decoded) rotated.recycle()
        decoded.recycle()

        bitmapCache.remove(fileName)
        _version.value = _version.value + 1
        return fileName
    }

    fun resolveFile(fileName: String): File? {
        val safe = sanitizeFileName(fileName) ?: return null
        val file = File(attachmentsDir, safe)
        return if (file.exists()) file else null
    }

    suspend fun loadBitmap(fileName: String, maxDimPx: Int = 1280): Bitmap? = withContext(Dispatchers.IO) {
        val safe = sanitizeFileName(fileName) ?: return@withContext null
        val cacheKey = "${safe}_$maxDimPx"
        bitmapCache.get(cacheKey)?.let { return@withContext it }

        val file = File(attachmentsDir, safe)
        if (!file.exists()) return@withContext null

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null

        var sample = 1
        while (max(bounds.outWidth / sample, bounds.outHeight / sample) > maxDimPx * 2) {
            sample *= 2
        }
        val bmp = BitmapFactory.decodeFile(
            file.absolutePath,
            BitmapFactory.Options().apply { inSampleSize = sample },
        ) ?: return@withContext null

        bitmapCache.put(cacheKey, bmp)
        bmp
    }

    suspend fun listAllAttachmentFiles(): List<File> = withContext(Dispatchers.IO) {
        attachmentsDir.listFiles()
            ?.filter { it.isFile && it.extension.lowercase(Locale.ROOT) in allowedExts }
            ?.sortedBy { it.name }
            .orEmpty()
    }

    suspend fun countAttachments(): Int = withContext(Dispatchers.IO) {
        attachmentsDir.listFiles()
            ?.count { it.isFile && it.extension.lowercase(Locale.ROOT) in allowedExts }
            ?: 0
    }

    suspend fun saveRestoredAttachment(fileName: String, bytes: ByteArray): Boolean = withContext(Dispatchers.IO) {
        val safe = sanitizeFileName(fileName) ?: return@withContext false
        val target = File(attachmentsDir, safe)
        if (target.exists()) return@withContext false
        target.writeBytes(bytes)
        _version.value = _version.value + 1
        true
    }

    suspend fun saveSyncedAttachment(fileName: String, bytes: ByteArray, overwrite: Boolean = false): Boolean =
        withContext(Dispatchers.IO) {
            val safe = sanitizeFileName(fileName) ?: return@withContext false
            val target = File(attachmentsDir, safe)
            if (target.exists() && !overwrite) return@withContext false
            target.writeBytes(bytes)
            bitmapCache.evictAll()
            _version.value = _version.value + 1
            true
        }

    suspend fun readAttachmentBytes(fileName: String): ByteArray? = withContext(Dispatchers.IO) {
        val file = resolveFile(fileName) ?: return@withContext null
        runCatching { file.readBytes() }.getOrNull()
    }

    /**
     * Re-compresses a local attachment into a cloud-friendly JPEG (<= 1280px, quality 72)
     * so chunked Firestore uploads stay compact and fast without modifying the local original.
     */
    suspend fun compressForCloudBytes(fileName: String, maxEdge: Int = 1280, quality: Int = 72): ByteArray? =
        withContext(Dispatchers.IO) {
            val file = resolveFile(fileName) ?: return@withContext null
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                    return@runCatching file.readBytes()
                }
                var sample = 1
                while (max(bounds.outWidth / sample, bounds.outHeight / sample) > maxEdge * 2) {
                    sample *= 2
                }
                val decoded = BitmapFactory.decodeFile(
                    file.absolutePath,
                    BitmapFactory.Options().apply { inSampleSize = sample },
                ) ?: return@runCatching file.readBytes()
                val scaled = scaleDownIfNeeded(decoded, maxEdge)
                val out = java.io.ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
                if (scaled !== decoded) scaled.recycle()
                decoded.recycle()
                val compressed = out.toByteArray()
                val original = file.readBytes()
                if (compressed.size < original.size) compressed else original
            }.getOrNull()
        }

    suspend fun deleteAttachment(fileName: String): Boolean = withContext(Dispatchers.IO) {
        val safe = sanitizeFileName(fileName) ?: return@withContext false
        val file = File(attachmentsDir, safe)
        val removed = file.exists() && file.delete()
        if (removed) {
            bitmapCache.evictAll()
            _version.value = _version.value + 1
        }
        removed
    }

    fun shareAttachment(fileName: String): Boolean {
        val file = resolveFile(fileName) ?: return false
        return runCatching {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file,
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/jpeg"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, "Share photo").apply {
                if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }

    fun sanitizeFileName(raw: String): String? {
        val trimmed = raw.trim().substringAfterLast('/').substringAfterLast('\\')
        if (trimmed.isEmpty() || trimmed.contains("..") || trimmed.contains('\u0000')) return null
        val cleaned = trimmed.replace(Regex("""[^A-Za-z0-9._-]+"""), "_")
        val ext = cleaned.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return if (ext in allowedExts) cleaned else null
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            else -> return bitmap
        }
        return runCatching {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }.getOrDefault(bitmap)
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxEdge: Int): Bitmap {
        val longest = max(bitmap.width, bitmap.height)
        if (longest <= maxEdge) return bitmap
        val ratio = maxEdge.toFloat() / longest.toFloat()
        val targetW = max(1, (bitmap.width * ratio).roundToInt())
        val targetH = max(1, (bitmap.height * ratio).roundToInt())
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }

    companion object {
        val allowedExts = setOf("jpg", "jpeg", "png", "webp")
    }
}
