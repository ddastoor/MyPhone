package com.myphone.dialer.system

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle

/**
 * Copies private values (masked Quick Snippets, prompts containing call notes) with Android's
 * "sensitive" clip flag, so the Android 13+ clipboard preview and keyboard clipboard history hide them.
 */
object SensitiveClipboard {

    private const val EXTRA_IS_SENSITIVE_COMPAT = "android.content.extra.IS_SENSITIVE"

    fun copy(context: Context, label: String, text: String): Boolean {
        val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return false
        val clip = ClipData.newPlainText(label, text)
        clip.description.extras = PersistableBundle().apply {
            val key = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ClipDescription.EXTRA_IS_SENSITIVE
            } else {
                EXTRA_IS_SENSITIVE_COMPAT
            }
            putBoolean(key, true)
        }
        return runCatchingLogged { clipboard.setPrimaryClip(clip) }.isSuccess
    }
}
