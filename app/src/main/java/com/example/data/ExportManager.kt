package com.example.data

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.print.PrintAttributes
import android.print.PrintManager
import android.provider.OpenableColumns
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class ExportManager(private val context: Context) {

    // Hold a reference while PrintManager completes rendering to prevent premature GC
    private var activePrintWebView: WebView? = null

    suspend fun writeToUri(uri: Uri, content: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openOutputStream(uri, "wt")?.bufferedWriter(Charsets.UTF_8)?.use {
                it.write(content)
            } ?: return@runCatching false
            true
        }.getOrDefault(false)
    }

    suspend fun shareTextFile(fileName: String, mimeType: String, content: String): Boolean {
        val exportFile = withContext(Dispatchers.IO) {
            runCatching {
                val dir = File(context.cacheDir, "exports").apply { mkdirs() }
                val file = File(dir, sanitizeExportFileName(fileName))
                file.writeText(content, Charsets.UTF_8)
                file
            }.getOrNull()
        } ?: return false

        return runCatching {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                exportFile,
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, "Share document").apply {
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }

    suspend fun writeVaultZipToUri(
        uri: Uri,
        notes: List<VaultNoteRecord>,
        options: VaultExportOptions,
        templates: List<VaultTemplateRecord> = emptyList(),
        attachments: List<VaultAttachmentRecord> = emptyList(),
    ): Result<VaultExportCounts> = withContext(Dispatchers.IO) {
        runCatching {
            val out = context.contentResolver.openOutputStream(uri, "w")
                ?: error("Could not open destination file for writing.")
            out.use { stream ->
                VaultBackupCodec.writeVaultZipDetailed(
                    output = stream,
                    notes = notes,
                    options = options,
                    templates = templates,
                    attachments = attachments,
                )
            }
        }
    }

    suspend fun shareVaultZip(
        fileName: String,
        notes: List<VaultNoteRecord>,
        options: VaultExportOptions,
        templates: List<VaultTemplateRecord> = emptyList(),
        attachments: List<VaultAttachmentRecord> = emptyList(),
    ): Result<VaultExportCounts> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            val safeName = sanitizeExportFileName(fileName).let {
                if (it.endsWith(".zip", ignoreCase = true)) it else "$it.zip"
            }
            val file = File(dir, safeName)
            val counts = file.outputStream().use { out ->
                VaultBackupCodec.writeVaultZipDetailed(
                    output = out,
                    notes = notes,
                    options = options,
                    templates = templates,
                    attachments = attachments,
                )
            }
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file,
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/zip"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, "Share vault backup").apply {
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            withContext(Dispatchers.Main) {
                context.startActivity(chooser)
            }
            counts
        }
    }

    suspend fun readVaultZipPreview(uri: Uri): Result<VaultArchivePreview> = withContext(Dispatchers.IO) {
        runCatching {
            val name = runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
            }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Backup.zip"

            val input = context.contentResolver.openInputStream(uri)
                ?: error("Could not open backup archive for reading.")
            input.use { stream ->
                VaultBackupCodec.readVaultZip(input = stream, sourceName = name)
            }
        }
    }

    fun printHtmlAsPdf(activity: Activity, jobTitle: String, html: String, onError: (String) -> Unit) {
        try {
            val webView = WebView(activity)
            webView.settings.javaScriptEnabled = false
            webView.settings.allowFileAccess = false
            webView.settings.allowContentAccess = false
            activePrintWebView = webView

            webView.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = true

                override fun onPageFinished(view: WebView?, url: String?) {
                    if (view == null) return
                    val printManager = activity.getSystemService(Context.PRINT_SERVICE) as? PrintManager
                    if (printManager == null) {
                        onError("Print service is unavailable on this device.")
                        activePrintWebView = null
                        return
                    }
                    val safeJob = sanitizeExportFileName(jobTitle).removeSuffix(".pdf")
                    val adapter = view.createPrintDocumentAdapter(safeJob)
                    val attributes = PrintAttributes.Builder()
                        .setMediaSize(PrintAttributes.MediaSize.NA_LETTER)
                        .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                        .build()
                    printManager.print(safeJob, adapter, attributes)
                }
            }
            webView.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
        } catch (ex: Exception) {
            onError(ex.message ?: "Unable to prepare PDF print preview.")
            activePrintWebView = null
        }
    }

    fun sanitizeExportFileName(raw: String): String =
        raw.trim()
            .replace(Regex("""[\\/:*?"<>|]+"""), "_")
            .replace(Regex("""\s+"""), "_")
            .take(64)
            .ifEmpty { "draftpad_export" }
}
