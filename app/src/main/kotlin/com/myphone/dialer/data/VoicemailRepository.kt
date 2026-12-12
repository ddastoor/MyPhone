package com.myphone.dialer.data

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.VoicemailContract
import androidx.core.content.ContextCompat
import com.myphone.dialer.data.db.AppDatabaseHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import com.myphone.dialer.system.runCatchingLogged

data class VoicemailItem(
    val id: Long,
    val number: String,
    val senderName: String?,
    val timestampMillis: Long,
    val durationSeconds: Long,
    val transcription: String,
    val isRead: Boolean,
    val isLocalOnly: Boolean = false,
    val contentUriString: String? = null,
)

class VoicemailRepository(
    private val context: Context,
    private val dbHelper: AppDatabaseHelper,
    private val contactsRepository: ContactsRepository,
) {
    private val _voicemails = MutableStateFlow<List<VoicemailItem>>(emptyList())
    private var nameOf: (String?) -> String? = { contactsRepository.lookupDisplayName(it) }
    val voicemailsFlow: StateFlow<List<VoicemailItem>> = _voicemails.asStateFlow()

    init {
        // In the background: app start-up must not wait for the voicemail list.
        if (com.myphone.dialer.system.BackgroundWork.runInline) {
            refresh()
        } else {
            Thread { com.myphone.dialer.system.runCatchingLogged { refresh() } }.apply { name = "voicemail-load" }.start()
        }
    }

    @Synchronized
    fun refresh() {
        // One indexed name lookup for all rows instead of a contacts query per voicemail.
        nameOf = contactsRepository.displayNameResolver()
        val sys = querySystemVoicemails()
        val local = readLocalVoicemails()
        _voicemails.value = (sys + local).sortedByDescending { it.timestampMillis }
    }

    fun markRead(item: VoicemailItem) {
        if (item.isLocalOnly) {
            val localId = -item.id
            dbHelper.writableDatabase.update(
                AppDatabaseHelper.TABLE_LOCAL_VOICEMAILS,
                ContentValues().apply { put("is_read", 1) },
                "id = ?",
                arrayOf(localId.toString()),
            )
        } else {
            runCatchingLogged {
                val uri = ContentUris.withAppendedId(VoicemailContract.Voicemails.CONTENT_URI, item.id)
                context.contentResolver.update(
                    uri,
                    ContentValues().apply { put(VoicemailContract.Voicemails.IS_READ, 1) },
                    null,
                    null,
                )
            }
        }
        refresh()
    }

    fun delete(item: VoicemailItem) {
        if (item.isLocalOnly) {
            val localId = -item.id
            dbHelper.writableDatabase.delete(
                AppDatabaseHelper.TABLE_LOCAL_VOICEMAILS,
                "id = ?",
                arrayOf(localId.toString()),
            )
        } else {
            runCatchingLogged {
                val uri = ContentUris.withAppendedId(VoicemailContract.Voicemails.CONTENT_URI, item.id)
                context.contentResolver.delete(uri, null, null)
            }
        }
        refresh()
    }

    private fun querySystemVoicemails(): List<VoicemailItem> {
        val hasRead = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_VOICEMAIL,
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasRead) return emptyList()

        return runCatchingLogged {
            val list = mutableListOf<VoicemailItem>()
            val projection = arrayOf(
                VoicemailContract.Voicemails._ID,
                VoicemailContract.Voicemails.NUMBER,
                VoicemailContract.Voicemails.DATE,
                VoicemailContract.Voicemails.DURATION,
                VoicemailContract.Voicemails.TRANSCRIPTION,
                VoicemailContract.Voicemails.IS_READ,
                VoicemailContract.Voicemails.HAS_CONTENT,
            )
            context.contentResolver.query(
                VoicemailContract.Voicemails.CONTENT_URI,
                projection,
                "${VoicemailContract.Voicemails.DELETED} = 0",
                null,
                "${VoicemailContract.Voicemails.DATE} DESC",
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(0)
                    val number = cursor.getString(1)?.trim().orEmpty().ifEmpty { "Unknown" }
                    val hasContent = cursor.getInt(6) != 0
                    val contentUri = if (hasContent) {
                        ContentUris.withAppendedId(VoicemailContract.Voicemails.CONTENT_URI, id).toString()
                    } else {
                        null
                    }
                    list.add(
                        VoicemailItem(
                            id = id,
                            number = number,
                            senderName = nameOf(number),
                            timestampMillis = cursor.getLong(2),
                            durationSeconds = cursor.getLong(3),
                            transcription = cursor.getString(4) ?: "",
                            isRead = cursor.getInt(5) != 0,
                            isLocalOnly = false,
                            contentUriString = contentUri,
                        )
                    )
                }
            }
            list
        }.getOrDefault(emptyList())
    }

    private fun readLocalVoicemails(): List<VoicemailItem> {
        val db = dbHelper.readableDatabase
        val list = mutableListOf<VoicemailItem>()
        db.rawQuery(
            """
            SELECT id, number, sender_name, timestamp_millis, duration_seconds, transcription, is_read
            FROM ${AppDatabaseHelper.TABLE_LOCAL_VOICEMAILS}
            ORDER BY timestamp_millis DESC
            """.trimIndent(),
            null,
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val number = cursor.getString(1)
                list.add(
                    VoicemailItem(
                        id = -cursor.getLong(0),
                        number = number,
                        senderName = cursor.getString(2)?.takeIf { it.isNotBlank() }
                            ?: nameOf(number),
                        timestampMillis = cursor.getLong(3),
                        durationSeconds = cursor.getLong(4),
                        transcription = cursor.getString(5) ?: "",
                        isRead = cursor.getInt(6) != 0,
                        isLocalOnly = true,
                    )
                )
            }
        }
        return list
    }
}
