package com.myphone.dialer.system

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.myphone.dialer.MainActivity
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.R
import com.myphone.dialer.domain.telecom.DialUriBuilder

/**
 * Publishes up to 4 dynamic launcher shortcuts (Dialpad, Toggle Spam Shield, and top 2
 * Speed-Dials / Favorite contacts) via [ShortcutManagerCompat].
 */
object AppShortcutsPublisher {

    const val MAX_SHORTCUTS = 4

    fun buildShortcuts(context: Context): List<ShortcutInfoCompat> {
        val app = context.applicationContext as? MyPhoneApplication
        val shieldActive = app?.container?.settingsRepository?.currentSettings
            ?.isStrictFocusShieldActive() ?: false

        val list = mutableListOf<ShortcutInfoCompat>()

        list.add(
            ShortcutInfoCompat.Builder(context, "shortcut_dialpad")
                .setShortLabel("Dialpad")
                .setLongLabel("Open Dialpad")
                .setRank(0)
                .setIcon(IconCompat.createWithResource(context, R.drawable.ic_phone_notification))
                .setIntent(
                    Intent(context, MainActivity::class.java).apply {
                        action = MainActivity.ACTION_OPEN_DIALPAD
                    }
                )
                .build()
        )

        list.add(
            ShortcutInfoCompat.Builder(context, "shortcut_spam_shield")
                .setShortLabel(if (shieldActive) "Shield ON" else "Spam Shield")
                .setLongLabel(if (shieldActive) "Turn off Strict Focus Shield" else "Enable 60m Strict Focus Shield")
                .setRank(1)
                .setIcon(IconCompat.createWithResource(context, R.drawable.ic_shield_tile))
                .setIntent(
                    Intent(context, MainActivity::class.java).apply {
                        action = MainActivity.ACTION_TOGGLE_SPAM_SHIELD
                    }
                )
                .build()
        )

        if (app != null) {
            val speedDials = runCatching {
                app.container.speedDialRepository.getSpeedDialsSnapshot().values
                    .sortedBy { it.digit }
                    .map { entry ->
                        val label = entry.displayLabel.takeIf { it.isNotBlank() } ?: entry.phoneNumber
                        "speed_${entry.digit}" to (label to entry.phoneNumber)
                    }
            }.getOrDefault(emptyList())

            val favorites = runCatching {
                app.container.contactsRepository.contactsFlow.value
                    .filter { it.isFavorite && it.primaryNumber.isNotBlank() }
                    .map { contact ->
                        "fav_${contact.id}" to (contact.displayName to contact.primaryNumber)
                    }
            }.getOrDefault(emptyList())

            val quickContacts = (speedDials + favorites)
                .distinctBy { it.second.second }
                .take(MAX_SHORTCUTS - list.size)

            quickContacts.forEachIndexed { index, (id, pair) ->
                val (label, number) = pair
                list.add(
                    ShortcutInfoCompat.Builder(context, id)
                        .setShortLabel(label.take(18))
                        .setLongLabel("Dial $label")
                        .setRank(2 + index)
                        .setIcon(IconCompat.createWithResource(context, R.drawable.ic_phone_notification))
                        .setIntent(
                            Intent(Intent.ACTION_DIAL, DialUriBuilder.buildTelUri(number)).apply {
                                setClass(context, MainActivity::class.java)
                            }
                        )
                        .build()
                )
            }
        }

        return list.take(MAX_SHORTCUTS)
    }

    fun publish(context: Context): Boolean {
        return runCatching {
            val shortcuts = buildShortcuts(context)
            ShortcutManagerCompat.setDynamicShortcuts(context, shortcuts)
            true
        }.getOrDefault(false)
    }
}
