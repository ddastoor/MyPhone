package com.myphone.dialer

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import com.myphone.dialer.domain.telecom.BusinessCardOcrParser
import com.myphone.dialer.domain.telecom.ParsedBusinessCard
import java.io.ByteArrayOutputStream
import com.myphone.dialer.system.runCatchingLogged

/**
 * Exported trampoline Activity accepting shared OCR text (Google Lens / Circle-to-Search)
 * and `.vcf` vCard files (`ACTION_SEND` / `ACTION_VIEW`), parsing them 100% offline,
 * and routing into [MainActivity] (`ACTION_IMPORT_SHARED_CONTACT`).
 */
class ShareImportActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            val parsedCard = extractImportCardFromIntent(this, intent)
            if (parsedCard != null && parsedCard.hasUsefulData) {
                val mainIntent = Intent(this, MainActivity::class.java).apply {
                    action = MainActivity.ACTION_IMPORT_SHARED_CONTACT
                    putExtra(MainActivity.EXTRA_SHARED_NAME, parsedCard.displayName)
                    putExtra(MainActivity.EXTRA_SHARED_PHONE, parsedCard.primaryPhone)
                    putExtra(MainActivity.EXTRA_SHARED_EMAIL, parsedCard.email)
                    putExtra(MainActivity.EXTRA_SHARED_ADDRESS, parsedCard.postalAddress)
                    putExtra(MainActivity.EXTRA_SHARED_NOTES, parsedCard.notes)
                    putExtra(MainActivity.EXTRA_SHARED_UPI, parsedCard.upiId)
                    MainActivity.attachInternalToken(this@ShareImportActivity, this)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                }
                startActivity(mainIntent)
            } else {
                Toast.makeText(this, "No contact details found in shared content", Toast.LENGTH_SHORT).show()
            }
        } catch (_: Exception) {
            Toast.makeText(this, "Unable to read shared content", Toast.LENGTH_SHORT).show()
        } finally {
            finish()
        }
    }

    companion object {
        private const val MAX_IMPORT_BYTES = 256 * 1024

        fun extractImportCardFromIntent(
            context: Context,
            intent: Intent?,
        ): ParsedBusinessCard? {
            if (intent == null) return null
            val action = intent.action
            val mimeType = intent.type.orEmpty().lowercase()
            val isVCardMime = mimeType == "text/x-vcard" || mimeType == "text/vcard"

            if (action == Intent.ACTION_SEND) {
                val streamUri = readStreamUri(intent)
                val sharedText = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
                    ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()

                val rawPayload = when {
                    isVCardMime && streamUri != null -> readBoundedText(context, streamUri) ?: sharedText
                    !sharedText.isNullOrBlank() -> sharedText
                    streamUri != null -> readBoundedText(context, streamUri)
                    else -> null
                }
                return BusinessCardOcrParser.parseSharedPayload(rawPayload)
            }

            if (action == Intent.ACTION_VIEW) {
                val dataUri = intent.data ?: readStreamUri(intent)
                val rawPayload = if (dataUri != null) {
                    readBoundedText(context, dataUri)
                } else {
                    intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
                }
                return BusinessCardOcrParser.parseSharedPayload(rawPayload)
            }

            return null
        }

        private fun readStreamUri(intent: Intent): Uri? {
            return runCatchingLogged {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
            }.getOrNull()
        }

        internal fun isAllowedImportUri(context: Context, uri: Uri): Boolean {
            if (!uri.scheme.equals(ContentResolver.SCHEME_CONTENT, ignoreCase = true)) {
                return false
            }
            val ownAuthority = "${context.packageName}.fileprovider"
            if (uri.authority.equals(ownAuthority, ignoreCase = true)) {
                return false
            }
            return true
        }

        private fun readBoundedText(context: Context, uri: Uri): String? {
            if (!isAllowedImportUri(context, uri)) return null
            return runCatchingLogged {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    val buffer = ByteArray(8192)
                    val out = ByteArrayOutputStream()
                    var total = 0
                    while (total < MAX_IMPORT_BYTES) {
                        val toRead = minOf(buffer.size, MAX_IMPORT_BYTES - total)
                        val read = input.read(buffer, 0, toRead)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                        total += read
                    }
                    out.toString(Charsets.UTF_8.name())
                }
            }.getOrNull()
        }
    }
}
