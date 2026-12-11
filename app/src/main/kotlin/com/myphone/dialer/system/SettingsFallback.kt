package com.myphone.dialer.system

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast

/**
 * When Android stops showing a role/permission prompt (the user chose "Don't ask again" or denied it
 * twice), the request returns immediately with no UI. Buttons that would otherwise appear dead open
 * the matching system settings page instead.
 */
object SettingsFallback {

    /** A role request answered faster than this cannot have shown the system chooser. */
    const val INSTANT_DENIAL_MILLIS = 700L

    fun openDefaultAppsSettings(context: Context, hint: String) {
        launch(context, Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS), hint)
    }

    fun openAppPermissionSettings(context: Context, hint: String) {
        launch(
            context,
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
            hint,
        )
    }

    private fun launch(context: Context, intent: Intent, hint: String) {
        // Phone makers move or remove some settings pages: fall back to MyPhone's App info, then to
        // the Settings home, and always say what to look for.
        val candidates = listOf(
            intent,
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
            Intent(Settings.ACTION_SETTINGS),
        )
        for (candidate in candidates) {
            val started = runCatchingLogged {
                context.startActivity(candidate.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.isSuccess
            if (started) break
        }
        Toast.makeText(context, hint, Toast.LENGTH_LONG).show()
    }
}
