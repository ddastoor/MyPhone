package com.myphone.dialer

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity

/**
 * Share-sheet target "Send to contact": text shared from any app (an address, a link, a note) is
 * handed to MyPhone, which asks whom to send it to and opens SMS or WhatsApp with it filled in.
 * Nothing is sent without the user tapping Send there.
 */
class SendToContactActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            val text = intent?.takeIf { it.action == Intent.ACTION_SEND }
                ?.let { it.getCharSequenceExtra(Intent.EXTRA_TEXT) ?: it.clipData?.takeIf { c -> c.itemCount > 0 }?.getItemAt(0)?.text }
                ?.toString()
                ?.trim()
                ?.take(MAX_TEXT_CHARS)
                .orEmpty()
            if (text.isEmpty()) {
                Toast.makeText(this, "Nothing to send", Toast.LENGTH_SHORT).show()
            } else {
                startActivity(
                    Intent(this, MainActivity::class.java).apply {
                        action = MainActivity.ACTION_SEND_TEXT_TO_CONTACT
                        putExtra(MainActivity.EXTRA_SHARED_TEXT, text)
                        MainActivity.attachInternalToken(this@SendToContactActivity, this)
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    },
                )
            }
        } finally {
            finish()
        }
    }

    companion object {
        const val MAX_TEXT_CHARS = 4_000
    }
}
