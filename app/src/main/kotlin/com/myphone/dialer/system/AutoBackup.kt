package com.myphone.dialer.system

import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.annotation.VisibleForTesting
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.myphone.dialer.MainActivity
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.R
import com.myphone.dialer.data.VaultCryptoCodec
import com.myphone.dialer.telecom.CallNotificationManager
import java.io.OutputStream
import java.security.KeyStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Automatic weekly backup: an encrypted Vault backup (.myphone, the same file "Export" makes) saved
 * in a folder you pick, once a week while the battery isn't low. The newest [KEEP_COPIES] that
 * MyPhone made are kept; it never touches other files there. Your passphrase is kept on the phone
 * sealed with an Android Keystore key, so the job can run while you sleep, and is needed to
 * restore.
 */
object AutoBackup {

    const val JOB_ID = 731_001
    const val KEEP_COPIES = 4
    const val INTERVAL_MILLIS = 7L * 24 * 60 * 60_000L
    const val FILE_EXTENSION = ".myphone"
    private const val FAILURE_NOTIFICATION_ID = 731_002
    private const val PREFS = "auto_backup"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_TREE_URI = "tree_uri"
    private const val KEY_SECRET = "sealed_passphrase"
    private const val KEY_LAST_AT = "last_at"
    private const val KEY_LAST_NAME = "last_name"
    private const val KEY_LAST_ERROR = "last_error"
    private const val KEY_CREATED = "created_documents"

    data class Status(
        val enabled: Boolean,
        val folderUri: String?,
        val lastBackupAtMillis: Long,
        val lastFileName: String?,
        val lastError: String?,
    )

    /** Where backups go: a folder picked with the system folder picker, or a fake in tests. */
    interface Folder {
        /** Creates [name] and returns its id (to delete it later) and a stream to write it. */
        fun create(name: String): Pair<String, OutputStream>
        fun delete(id: String): Boolean
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun status(context: Context): Status = prefs(context).let { p ->
        Status(
            enabled = p.getBoolean(KEY_ENABLED, false),
            folderUri = p.getString(KEY_TREE_URI, null),
            lastBackupAtMillis = p.getLong(KEY_LAST_AT, 0L),
            lastFileName = p.getString(KEY_LAST_NAME, null),
            lastError = p.getString(KEY_LAST_ERROR, null),
        )
    }

    fun isValidPassphrase(passphrase: String): Boolean = passphrase.length >= VaultCryptoCodec.MIN_PASSPHRASE_LENGTH

    fun fileNameFor(nowMillis: Long): String =
        "MyPhone backup " + SimpleDateFormat("yyyy-MM-dd HHmm", Locale.US).format(Date(nowMillis)) + FILE_EXTENSION

    fun turnOn(context: Context, treeUri: Uri, passphrase: String): Result<Unit> = runCatching {
        require(isValidPassphrase(passphrase)) { "Use at least ${VaultCryptoCodec.MIN_PASSPHRASE_LENGTH} characters" }
        runCatchingLogged {
            context.contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
        prefs(context).edit()
            .putBoolean(KEY_ENABLED, true)
            .putString(KEY_TREE_URI, treeUri.toString())
            .putString(KEY_SECRET, Secrets.seal(passphrase))
            .remove(KEY_LAST_ERROR)
            .apply()
        schedule(context)
    }

    fun turnOff(context: Context) {
        val treeUri = status(context).folderUri
        prefs(context).edit().putBoolean(KEY_ENABLED, false).remove(KEY_SECRET).remove(KEY_LAST_ERROR).apply()
        runCatchingLogged { context.getSystemService(JobScheduler::class.java)?.cancel(JOB_ID) }
        if (treeUri != null) {
            runCatchingLogged {
                context.contentResolver.releasePersistableUriPermission(
                    Uri.parse(treeUri),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
        }
    }

    /** Weekly, while the battery isn't low; kept across restarts. Leaves an existing schedule alone. */
    fun schedule(context: Context) {
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        if (scheduler.getPendingJob(JOB_ID) != null) return
        runCatchingLogged {
            scheduler.schedule(
                JobInfo.Builder(JOB_ID, ComponentName(context, AutoBackupJobService::class.java))
                    .setPeriodic(INTERVAL_MILLIS)
                    .setRequiresBatteryNotLow(true)
                    .setPersisted(true)
                    .build(),
            )
        }
    }

    /** Re-creates the weekly job if backup is on but the job was lost (force-stop clears jobs). */
    fun ensureScheduled(context: Context) {
        if (status(context).enabled) schedule(context)
    }

    /**
     * Makes a backup now. Returns the file name, or the reason it failed (also kept for Settings).
     * One at a time: "Back up now" and the weekly job never write or prune at once.
     */
    @Synchronized
    fun runNow(context: Context, folder: Folder? = null, nowMillis: Long = System.currentTimeMillis()): Result<String> {
        val status = status(context)
        val result = runCatching {
            check(status.enabled && status.folderUri != null) { "Automatic backup is off" }
            val sealed = prefs(context).getString(KEY_SECRET, null)
            val passphrase = sealed?.let { Secrets.open(it) }
                ?: error("The saved passphrase can't be read. Turn automatic backup on again.")
            val target = folder ?: SafFolder(context, Uri.parse(status.folderUri))
            val name = fileNameFor(nowMillis)
            val (id, stream) = try {
                target.create(name)
            } catch (e: Exception) {
                throw IllegalStateException("Can't write to the backup folder. Choose it again.", e)
            }
            try {
                stream.use { out ->
                    val app = context.applicationContext as MyPhoneApplication
                    app.container.vaultBackupRepository.exportVaultToStream(out, passphrase)
                }
            } catch (e: Exception) {
                runCatching { target.delete(id) }
                throw e
            }
            val created = (createdIds(context) + id)
            val keep = created.takeLast(KEEP_COPIES)
            created.dropLast(KEEP_COPIES).forEach { old -> runCatching { target.delete(old) } }
            prefs(context).edit()
                .putLong(KEY_LAST_AT, nowMillis)
                .putString(KEY_LAST_NAME, name)
                .remove(KEY_LAST_ERROR)
                .putString(KEY_CREATED, keep.joinToString("\n"))
                .apply()
            name
        }
        result.exceptionOrNull()?.let { e ->
            prefs(context).edit().putString(KEY_LAST_ERROR, e.message ?: e.javaClass.simpleName).apply()
        }
        return result
    }

    private fun createdIds(context: Context): List<String> =
        prefs(context).getString(KEY_CREATED, null)?.split('\n')?.filter { it.isNotBlank() }.orEmpty()

    /** The picked folder's name ("Documents", "Backups"), for Settings. */
    fun folderLabel(context: Context, treeUri: String?): String? {
        if (treeUri == null) return null
        return runCatchingLogged {
            val tree = Uri.parse(treeUri)
            val doc = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            context.contentResolver.query(doc, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull() ?: Uri.parse(treeUri).lastPathSegment?.substringAfterLast(':')?.ifBlank { null }
    }

    internal fun notifyFailure(context: Context, reason: String) {
        CallNotificationManager.ensureChannels(context)
        val open = PendingIntent.getActivity(
            context,
            FAILURE_NOTIFICATION_ID,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CallNotificationManager.CHANNEL_SUGGESTIONS)
            .setSmallIcon(R.drawable.ic_phone_notification)
            .setContentTitle("Weekly backup didn't run")
            .setContentText(reason)
            .setStyle(NotificationCompat.BigTextStyle().bigText("$reason\nSettings → Insights & Vault backup → Automatic weekly backup."))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(FAILURE_NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Notifications are off: Settings still shows the error.
        }
    }

    private class SafFolder(private val context: Context, private val tree: Uri) : Folder {
        override fun create(name: String): Pair<String, OutputStream> {
            val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            val doc = DocumentsContract.createDocument(context.contentResolver, parent, "application/octet-stream", name)
                ?: error("The folder refused a new file")
            val stream = context.contentResolver.openOutputStream(doc, "w") ?: error("Can't open the new file")
            return doc.toString() to stream
        }

        override fun delete(id: String): Boolean = DocumentsContract.deleteDocument(context.contentResolver, Uri.parse(id))
    }

    /** Seals the passphrase with a key that never leaves the phone's Keystore. */
    internal object Secrets {
        private const val KEY_ALIAS = "myphone_auto_backup_v1"
        private const val IV_BYTES = 12

        @VisibleForTesting
        internal var keyOverride: SecretKey? = null

        private fun key(): SecretKey {
            keyOverride?.let { return it }
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            generator.init(
                KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
            return generator.generateKey()
        }

        fun seal(plain: String): String {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
            val sealed = cipher.iv + cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            return Base64.encodeToString(sealed, Base64.NO_WRAP)
        }

        fun open(sealed: String): String? = runCatchingLogged {
            val bytes = Base64.decode(sealed, Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, IV_BYTES))
            }
            String(cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES), Charsets.UTF_8)
        }.getOrNull()
    }
}

/** Runs the weekly backup off the main thread. */
class AutoBackupJobService : JobService() {
    override fun onStartJob(params: JobParameters?): Boolean {
        Thread {
            val result = AutoBackup.runNow(applicationContext)
            result.exceptionOrNull()?.let { e ->
                if (AutoBackup.status(applicationContext).enabled) {
                    AutoBackup.notifyFailure(applicationContext, e.message ?: "Unknown error")
                }
            }
            jobFinished(params, false)
        }.apply { name = "auto-backup" }.start()
        return true
    }

    // The backup thread finishes on its own; the weekly schedule carries on, so no extra retry.
    override fun onStopJob(params: JobParameters?): Boolean = false
}
