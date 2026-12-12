package com.myphone.dialer.system

import android.content.ClipboardManager
import android.content.Context

/**
 * Reads the clipboard only when its content changed since the last read. Android 12+ shows "MyPhone
 * pasted from your clipboard" every time an app reads clip data; looking at the clip's description
 * (its timestamp) doesn't count, so unchanged content is served from the last read.
 */
object ClipboardReader {

    private var lastTimestamp: Long = -1L
    private var lastText: String = ""

    @Synchronized
    fun text(context: Context): String = runCatchingLogged {
        val cm = context.getSystemService(ClipboardManager::class.java) ?: return@runCatchingLogged ""
        val description = cm.primaryClipDescription ?: run {
            lastTimestamp = -1L
            lastText = ""
            return@runCatchingLogged ""
        }
        val stamp = description.timestamp
        if (stamp > 0L && stamp == lastTimestamp) return@runCatchingLogged lastText
        val text = cm.primaryClip?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)
            ?.coerceToText(context)
            ?.toString()
            ?.trim()
            .orEmpty()
        lastTimestamp = stamp
        lastText = text
        text
    }.getOrDefault("")

    @Synchronized
    internal fun clear() {
        lastTimestamp = -1L
        lastText = ""
    }
}
