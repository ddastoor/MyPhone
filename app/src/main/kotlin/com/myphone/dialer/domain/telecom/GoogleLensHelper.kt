package com.myphone.dialer.domain.telecom

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.widget.Toast

/**
 * Outbound launcher for Google Lens (`com.google.ar.lens` or `googleapp://lens`
 * via Google App), falling back safely to the device camera or polite Toast feedback.
 */
object GoogleLensHelper {

    const val GOOGLE_LENS_PACKAGE = "com.google.ar.lens"
    const val GOOGLE_QUICK_SEARCH_BOX_PACKAGE = "com.google.android.googlequicksearchbox"
    const val LENS_DEEP_LINK_URI = "googleapp://lens"

    fun buildLensLaunchIntent(context: Context): Intent? {
        val pm = context.packageManager
        val directLens = runCatching {
            pm.getLaunchIntentForPackage(GOOGLE_LENS_PACKAGE)
        }.getOrNull()
        if (directLens != null) {
            return directLens.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }

        val quickSearchLens = Intent(Intent.ACTION_VIEW, Uri.parse(LENS_DEEP_LINK_URI)).apply {
            setPackage(GOOGLE_QUICK_SEARCH_BOX_PACKAGE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (isResolvable(context, quickSearchLens)) {
            return quickSearchLens
        }

        val genericLensUri = Intent(Intent.ACTION_VIEW, Uri.parse(LENS_DEEP_LINK_URI)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (isResolvable(context, genericLensUri)) {
            return genericLensUri
        }
        return null
    }

    fun buildCameraFallbackIntent(): Intent =
        Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    fun launchGoogleLens(
        context: Context,
        onFeedback: ((String) -> Unit)? = null,
    ): Boolean {
        val lensIntent = buildLensLaunchIntent(context)
        if (lensIntent != null) {
            val started = runCatching {
                context.startActivity(lensIntent)
                true
            }.getOrDefault(false)
            if (started) return true
        }

        val cameraIntent = buildCameraFallbackIntent()
        if (isResolvable(context, cameraIntent)) {
            val startedCamera = runCatching {
                context.startActivity(cameraIntent)
                true
            }.getOrDefault(false)
            if (startedCamera) {
                val msg = "Google Lens not found; opened Camera instead"
                onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                return true
            }
        }

        val msg = "Google Lens is not installed on this device"
        onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        return false
    }

    private fun isResolvable(context: Context, intent: Intent): Boolean {
        return runCatching {
            context.packageManager.queryIntentActivities(intent, 0).isNotEmpty()
        }.getOrDefault(false)
    }
}
