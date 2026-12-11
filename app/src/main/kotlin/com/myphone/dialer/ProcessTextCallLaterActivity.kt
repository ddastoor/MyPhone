package com.myphone.dialer

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import com.myphone.dialer.domain.telecom.SmartDialClipParser
import com.myphone.dialer.system.runCatchingLogged

/**
 * Floating text selection ("Call later") activity for ACTION_PROCESS_TEXT (Feature #8).
 * Extracts a phone number and surrounding note snippet from highlighted text in any app
 * and routes directly into [MainActivity]'s CallbackReminderDialog without saving a contact.
 */
class ProcessTextCallLaterActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            val selectedText = runCatchingLogged {
                intent?.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
            }.getOrNull()
            val extracted = extractCallLaterTarget(selectedText)
            if (extracted != null) {
                val (number, label, noteSnippet) = extracted
                val scheduleIntent = Intent(this, MainActivity::class.java).apply {
                    action = MainActivity.ACTION_SCHEDULE_CALL_LATER
                    putExtra(MainActivity.EXTRA_DIAL_NUMBER, number)
                    putExtra(MainActivity.EXTRA_CALL_LATER_NAME, label)
                    putExtra(MainActivity.EXTRA_CALL_LATER_NOTE, noteSnippet)
                    MainActivity.attachInternalToken(this@ProcessTextCallLaterActivity, this)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                }
                startActivity(scheduleIntent)
            } else {
                Toast.makeText(this, "No phone number found in selected text", Toast.LENGTH_SHORT).show()
            }
        } catch (_: Exception) {
            Toast.makeText(this, "Unable to read selected text", Toast.LENGTH_SHORT).show()
        } finally {
            finish()
        }
    }

    companion object {
        fun extractCallLaterTarget(rawText: String?): Triple<String, String, String>? {
            val trimmed = rawText?.trim().orEmpty()
            if (trimmed.isEmpty()) return null
            val firstLabeled = SmartDialClipParser.parseAll(trimmed).firstOrNull()
            val number = firstLabeled?.parsed?.dialableString
                ?: SmartDialClipParser.parse(trimmed)?.dialableString
                ?: return null
            val label = firstLabeled?.label.orEmpty()
            val noteSnippet = if (trimmed.length > number.length + 3) {
                trimmed.replace(Regex("""\s+"""), " ").take(140)
            } else {
                ""
            }
            return Triple(number, label, noteSnippet)
        }
    }
}
