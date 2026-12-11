package com.myphone.dialer.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.SecureFlagPolicy

/** Dialog policy for screens the user protects with a biometric lock: no screenshots or Recents preview. */
fun secureFlagPolicy(secure: Boolean): SecureFlagPolicy =
    if (secure) SecureFlagPolicy.SecureOn else SecureFlagPolicy.Inherit

/**
 * Marks the hosting activity window FLAG_SECURE while [enabled], so a biometric-locked full screen
 * (e.g. Call Insights) is blanked in the Recents thumbnail, screenshots and screen recordings.
 */
@Composable
fun SecureWindowEffect(enabled: Boolean) {
    val view = LocalView.current
    DisposableEffect(enabled, view) {
        val window = view.context.findHostActivity()?.window
        if (enabled && window != null) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
        } else {
            onDispose { }
        }
    }
}

internal tailrec fun Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
}
