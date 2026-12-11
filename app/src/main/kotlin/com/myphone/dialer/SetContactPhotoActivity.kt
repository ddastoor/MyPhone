package com.myphone.dialer

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.content.IntentCompat
import com.myphone.dialer.data.ContactPhotoWriter

/**
 * "Use as → Contact photo (MyPhone)" from Gallery or Google Photos. The image is copied (cropped
 * and shrunk) while this app has access to it, then MyPhone asks which contact gets it.
 */
class SetContactPhotoActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val source: Uri? = intent?.data
            ?: intent?.let { IntentCompat.getParcelableExtra(it, Intent.EXTRA_STREAM, Uri::class.java) }
        Thread {
            val ok = source != null &&
                ContactPhotoWriter.isAcceptableSource(applicationContext, source) &&
                ContactPhotoWriter.preparePending(applicationContext, source)
            runOnUiThread {
                if (ok) {
                    startActivity(
                        Intent(this, MainActivity::class.java).apply {
                            action = MainActivity.ACTION_SET_CONTACT_PHOTO
                            MainActivity.attachInternalToken(this@SetContactPhotoActivity, this)
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                        },
                    )
                } else {
                    Toast.makeText(this, "Couldn't read that picture", Toast.LENGTH_SHORT).show()
                }
                finish()
            }
        }.start()
    }
}
