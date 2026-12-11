package com.myphone.dialer

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import com.myphone.dialer.domain.telecom.SmartDialClipParser
import com.myphone.dialer.system.runCatchingLogged

/**
 * Floating text selection ("Dial / Chat") activity for ACTION_PROCESS_TEXT.
 * Parses selected text through [SmartDialClipParser] and routes dialable numbers
 * into [MainActivity]'s Dialpad without crashing on non-phone selections.
 */
class ProcessTextDialActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            val selectedText = runCatchingLogged {
                intent?.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
            }.getOrNull()
            val parsed = SmartDialClipParser.parse(selectedText)
            if (parsed != null) {
                val dialIntent = Intent(this, MainActivity::class.java).apply {
                    action = MainActivity.ACTION_PROCESS_TEXT_DIAL
                    putExtra(MainActivity.EXTRA_DIAL_NUMBER, parsed.dialableString)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                }
                startActivity(dialIntent)
            } else {
                Toast.makeText(this, "No phone number found in selected text", Toast.LENGTH_SHORT).show()
            }
        } catch (_: Exception) {
            Toast.makeText(this, "Unable to read selected text", Toast.LENGTH_SHORT).show()
        } finally {
            finish()
        }
    }
}
