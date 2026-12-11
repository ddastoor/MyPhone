package com.myphone.dialer.domain.export

import android.content.ClipData
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.data.VoiceCallNote
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import com.myphone.dialer.system.runCatchingLogged

/**
 * Handles secure FileProvider exports to Google Docs / Google Sheets (with chooser fallbacks)
 * and direct Storage Access Framework (SAF) writing.
 */
object DocumentShareHelper {

    const val GOOGLE_DOCS_PACKAGE = "com.google.android.apps.docs.editors.docs"
    const val GOOGLE_SHEETS_PACKAGE = "com.google.android.apps.docs.editors.sheets"
    const val GOOGLE_DRIVE_PACKAGE = "com.google.android.apps.docs"
    private const val EXPORT_CACHE_TTL_MS = 60L * 60L * 1000L

    fun writeExportFileAndGetUri(
        context: Context,
        fileName: String,
        content: String,
    ): Uri? = writeBinaryExportFileAndGetUri(
        context = context,
        fileName = fileName,
        bytes = content.toByteArray(Charsets.UTF_8),
    )

    fun writeBinaryExportFileAndGetUri(
        context: Context,
        fileName: String,
        bytes: ByteArray,
    ): Uri? {
        return runCatchingLogged {
            val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val pruneCutoff = System.currentTimeMillis() - EXPORT_CACHE_TTL_MS
            exportsDir.listFiles()?.forEach { file ->
                if (file.isFile && file.lastModified() < pruneCutoff) {
                    runCatchingLogged { file.delete() }
                }
            }
            val safeName = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                .ifBlank { "export.txt" }
            val outFile = File(exportsDir, safeName)
            outFile.writeBytes(bytes)
            val authority = "${context.packageName}.fileprovider"
            try {
                FileProvider.getUriForFile(context, authority, outFile)
            } catch (_: IllegalArgumentException) {
                evictFileProviderCache(authority)
                FileProvider.getUriForFile(context, authority, outFile)
            }
        }.getOrNull()
    }

    fun buildOpenInDocsIntent(
        uri: Uri,
        mimeType: String = DocxWriter.DOCX_MIME_TYPE,
        title: String = "Contact Call Dossier",
        packageName: String? = GOOGLE_DOCS_PACKAGE,
    ): Intent {
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            putExtra(Intent.EXTRA_SUBJECT, title)
            if (!packageName.isNullOrBlank()) {
                setPackage(packageName)
            }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun launchOpenInDocs(
        context: Context,
        fileName: String,
        content: String,
        mimeType: String = DocxWriter.DOCX_MIME_TYPE,
        title: String = "Contact Call Dossier",
        onFeedback: ((String) -> Unit)? = null,
    ): Boolean {
        val baseName = fileName.substringBeforeLast('.').ifBlank { "contact-call-dossier" }
        val docxName = "$baseName.docx"
        val effectiveMime = if (mimeType == "text/markdown" || mimeType == "text/plain") {
            DocxWriter.DOCX_MIME_TYPE
        } else {
            mimeType
        }
        val docxBytes = DocxWriter.fromMarkdown(title = title, markdownContent = content)
        val uri = writeBinaryExportFileAndGetUri(context, docxName, docxBytes)
        if (uri == null) {
            val msg = "Unable to prepare dossier file"
            onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            return false
        }

        val viewDocs = buildOpenInDocsIntent(uri, effectiveMime, title, GOOGLE_DOCS_PACKAGE)
        if (isResolvable(context, viewDocs)) {
            val started = runCatchingLogged {
                context.startActivity(viewDocs)
                true
            }.getOrDefault(false)
            if (started) return true
        }

        val editDocs = Intent(Intent.ACTION_EDIT).apply {
            setDataAndType(uri, effectiveMime)
            putExtra(Intent.EXTRA_SUBJECT, title)
            setPackage(GOOGLE_DOCS_PACKAGE)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (isResolvable(context, editDocs)) {
            val started = runCatchingLogged {
                context.startActivity(editDocs)
                true
            }.getOrDefault(false)
            if (started) return true
        }

        val sendDocs = Intent(Intent.ACTION_SEND).apply {
            type = effectiveMime
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(title, uri)
            setPackage(GOOGLE_DOCS_PACKAGE)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (isResolvable(context, sendDocs)) {
            val started = runCatchingLogged {
                context.startActivity(sendDocs)
                true
            }.getOrDefault(false)
            if (started) return true
        }

        val genericSend = Intent(Intent.ACTION_SEND).apply {
            type = effectiveMime
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(title, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val startedChooser = runCatchingLogged {
            val chooser = Intent.createChooser(genericSend, "Open brief with").apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
        if (!startedChooser) {
            val msg = "No compatible document app available"
            onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
        return startedChooser
    }

    fun buildSaveToDriveIntent(
        uri: Uri,
        mimeType: String,
        title: String,
        packageName: String? = GOOGLE_DRIVE_PACKAGE,
    ): Intent {
        return Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(title, uri)
            if (!packageName.isNullOrBlank()) {
                setPackage(packageName)
            }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun getVoiceNoteUri(context: Context, file: File): Uri? {
        if (!file.exists() || file.length() <= 0L) return null
        return runCatchingLogged {
            val authority = "${context.packageName}.fileprovider"
            try {
                FileProvider.getUriForFile(context, authority, file)
            } catch (_: IllegalArgumentException) {
                evictFileProviderCache(authority)
                FileProvider.getUriForFile(context, authority, file)
            }
        }.getOrNull()
    }

    fun launchSaveVoiceNoteToDrive(
        context: Context,
        note: VoiceCallNote,
        callerLabel: String? = null,
        onFeedback: ((String) -> Unit)? = null,
    ): Boolean {
        val file = File(note.filePath)
        if (!file.exists() || file.length() <= 0L) {
            val msg = "Voice memo audio file not found"
            onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            return false
        }
        val uri = getVoiceNoteUri(context, file)
        if (uri == null) {
            val msg = "Unable to prepare voice memo for Google Drive"
            onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            return false
        }
        val who = callerLabel?.trim()?.takeIf { it.isNotEmpty() } ?: note.normalizedNumber
        val subject = "Voice memo - $who (${note.durationSeconds}s)"
        val driveIntent = buildSaveToDriveIntent(uri, "audio/mp4", subject, GOOGLE_DRIVE_PACKAGE)
        if (isResolvable(context, driveIntent)) {
            val started = runCatchingLogged {
                context.startActivity(driveIntent)
                true
            }.getOrDefault(false)
            if (started) return true
        }
        val fallback = buildSaveToDriveIntent(uri, "audio/mp4", subject, packageName = null)
        val chooserOk = runCatchingLogged {
            val chooser = Intent.createChooser(fallback, "Save voice memo to Drive").apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
        if (!chooserOk) {
            val msg = "Google Drive is not installed on this device"
            onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
        return chooserOk
    }

    fun launchSaveVaultToDrive(
        context: Context,
        jsonContent: String,
        fileName: String = "myphone-vault.json",
        onFeedback: ((String) -> Unit)? = null,
    ): Boolean {
        if (jsonContent.isBlank()) {
            val msg = "Vault backup is empty"
            onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            return false
        }
        val isEncrypted = fileName.endsWith(".myphone", ignoreCase = true)
        val mimeType = if (isEncrypted) "application/octet-stream" else "application/json"
        val uri = writeExportFileAndGetUri(context, fileName, jsonContent)
        if (uri == null) {
            val msg = "Unable to prepare Vault backup file"
            onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            return false
        }
        val title = if (isEncrypted) "MyPhone Encrypted Vault Backup" else "MyPhone Vault Backup"
        val driveIntent = buildSaveToDriveIntent(uri, mimeType, title, GOOGLE_DRIVE_PACKAGE)
        if (isResolvable(context, driveIntent)) {
            val started = runCatchingLogged {
                context.startActivity(driveIntent)
                true
            }.getOrDefault(false)
            if (started) return true
        }
        val fallback = buildSaveToDriveIntent(uri, mimeType, title, packageName = null)
        val chooserOk = runCatchingLogged {
            val chooser = Intent.createChooser(fallback, "Save Vault backup to Drive").apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
        if (!chooserOk) {
            val msg = "Google Drive is not installed on this device"
            onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
        return chooserOk
    }

    fun buildOpenInSheetsIntent(
        uri: Uri,
        title: String = "MyPhone Call Log",
        packageName: String? = GOOGLE_SHEETS_PACKAGE,
    ): Intent {
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "text/csv")
            putExtra(Intent.EXTRA_SUBJECT, title)
            if (!packageName.isNullOrBlank()) {
                setPackage(packageName)
            }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun launchOpenInSheets(
        context: Context,
        fileName: String = "myphone-call-log.csv",
        csvContent: String,
        title: String = "MyPhone Call Log",
        onFeedback: ((String) -> Unit)? = null,
    ): Boolean {
        val uri = writeExportFileAndGetUri(context, fileName, csvContent)
        if (uri == null) {
            val msg = "Unable to prepare CSV export file"
            onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            return false
        }

        val viewSheets = buildOpenInSheetsIntent(uri, title, GOOGLE_SHEETS_PACKAGE)
        if (isResolvable(context, viewSheets)) {
            val started = runCatchingLogged {
                context.startActivity(viewSheets)
                true
            }.getOrDefault(false)
            if (started) return true
        }

        val sendSheets = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(title, uri)
            setPackage(GOOGLE_SHEETS_PACKAGE)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (isResolvable(context, sendSheets)) {
            val started = runCatchingLogged {
                context.startActivity(sendSheets)
                true
            }.getOrDefault(false)
            if (started) return true
        }

        val genericSend = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(title, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val startedChooser = runCatchingLogged {
            val chooser = Intent.createChooser(genericSend, "Open CSV in Google Sheets").apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
        if (!startedChooser) {
            val msg = "No spreadsheet app available"
            onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
        return startedChooser
    }

    fun launchShareVCard(
        context: Context,
        contact: PhoneContact,
        targetPackage: String? = null,
        onFeedback: ((String) -> Unit)? = null,
    ): Boolean {
        val vcard = VCardCodec.exportVCard(contact)
        val fileName = VCardCodec.suggestedVcfFileName(contact)
        val uri = writeExportFileAndGetUri(context, fileName, vcard)
        if (uri == null) {
            val msg = "Unable to prepare contact card (.vcf)"
            onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            return false
        }

        if (!targetPackage.isNullOrBlank()) {
            val targeted = Intent(Intent.ACTION_SEND).apply {
                type = "text/x-vcard"
                putExtra(Intent.EXTRA_SUBJECT, contact.displayName)
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri(contact.displayName, uri)
                setPackage(targetPackage)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (isResolvable(context, targeted)) {
                val started = runCatchingLogged {
                    context.startActivity(targeted)
                    true
                }.getOrDefault(false)
                if (started) return true
            }
        }

        val genericSend = Intent(Intent.ACTION_SEND).apply {
            type = "text/x-vcard"
            putExtra(Intent.EXTRA_SUBJECT, contact.displayName)
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(contact.displayName, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val startedChooser = runCatchingLogged {
            val chooser = Intent.createChooser(genericSend, "Share contact (.vcf)").apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
        if (!startedChooser) {
            val msg = "No app available to share contact card"
            onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
        return startedChooser
    }

    fun launchShareVoiceNote(
        context: Context,
        note: VoiceCallNote,
        callerLabel: String? = null,
        onFeedback: ((String) -> Unit)? = null,
    ): Boolean {
        val file = File(note.filePath)
        if (!file.exists() || file.length() <= 0L) {
            val msg = "Voice memo audio file not found"
            onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            return false
        }

        val authority = "${context.packageName}.fileprovider"
        val uri = runCatchingLogged {
            try {
                FileProvider.getUriForFile(context, authority, file)
            } catch (_: IllegalArgumentException) {
                evictFileProviderCache(authority)
                FileProvider.getUriForFile(context, authority, file)
            }
        }.getOrNull()
        if (uri == null) {
            val msg = "Unable to share voice memo file"
            onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            return false
        }

        val subject = buildString {
            append("Voice memo (${note.durationSeconds}s)")
            val label = callerLabel?.trim().orEmpty().ifEmpty { note.normalizedNumber }
            if (label.isNotEmpty()) {
                append(" - ")
                append(label)
            }
        }
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "audio/mp4"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(subject, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val startedChooser = runCatchingLogged {
            val chooser = Intent.createChooser(sendIntent, "Share or save voice memo (.m4a)").apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
        if (!startedChooser) {
            val msg = "No app available to share voice memo"
            onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
        return startedChooser
    }

    fun writeTextToUri(
        contentResolver: ContentResolver,
        uri: Uri,
        content: String,
    ): Result<Unit> {
        if (uri.scheme == ContentResolver.SCHEME_FILE) {
            val path = uri.path ?: return Result.failure(FileNotFoundException("Invalid file URI"))
            return runCatchingLogged {
                val target = File(path)
                target.parentFile?.mkdirs()
                FileOutputStream(target, false).use { stream ->
                    stream.write(content.toByteArray(Charsets.UTF_8))
                    stream.flush()
                }
            }
        }
        return runCatchingLogged {
            val stream = runCatchingLogged { contentResolver.openOutputStream(uri, "wt") }
                .recoverCatching { contentResolver.openOutputStream(uri, "w") }
                .recoverCatching { contentResolver.openOutputStream(uri) }
                .getOrNull()
                ?: throw IOException("Unable to open destination file for writing")
            stream.use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
                out.flush()
            }
        }
    }

    /** FileProvider caches its roots per authority; drop them when the app's data folder moved. */
    internal fun evictFileProviderCache(authority: String) {
        runCatchingLogged {
            val cacheField = FileProvider::class.java.getDeclaredField("sCache").apply {
                isAccessible = true
            }
            val cache = cacheField.get(null) as? MutableMap<*, *> ?: return
            synchronized(cache) {
                cache.remove(authority)
            }
        }
    }

    private fun isResolvable(context: Context, intent: Intent): Boolean {
        return runCatchingLogged {
            context.packageManager.queryIntentActivities(intent, 0).isNotEmpty()
        }.getOrDefault(false)
    }
}
