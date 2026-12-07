package com.myphone.dialer.system

import android.content.Context
import android.content.Intent
import android.widget.Toast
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
                        MainActivity.attachInternalToken(context, this)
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

    fun buildPinnedContactShortcut(
        context: Context,
        contactId: Long,
        displayName: String,
        phoneNumber: String,
    ): ShortcutInfoCompat? {
        val cleanNumber = phoneNumber.trim()
        if (cleanNumber.isEmpty()) return null
        val label = displayName.trim().ifEmpty { cleanNumber }
        val shortcutId = "pin_contact_${contactId}_${cleanNumber.filter { it.isDigit() }.takeLast(8)}"
        return ShortcutInfoCompat.Builder(context, shortcutId)
            .setShortLabel(label.take(18))
            .setLongLabel("Call $label")
            .setIcon(IconCompat.createWithResource(context, R.drawable.ic_phone_notification))
            .setIntent(
                Intent(Intent.ACTION_DIAL, DialUriBuilder.buildTelUri(cleanNumber)).apply {
                    setClass(context, MainActivity::class.java)
                }
            )
            .build()
    }

    fun pinContactToHomeScreen(
        context: Context,
        contactId: Long,
        displayName: String,
        phoneNumber: String,
        onFeedback: ((String) -> Unit)? = null,
    ): Boolean {
        val shortcut = buildPinnedContactShortcut(context, contactId, displayName, phoneNumber)
            ?: return false
        return requestPinShortcutSafe(
            context = context,
            shortcut = shortcut,
            successMessage = "Pinned ${displayName.trim().ifEmpty { phoneNumber }} to Home screen",
            onFeedback = onFeedback,
        )
    }

    fun buildPinnedVoiceMemosShortcut(context: Context): ShortcutInfoCompat {
        return ShortcutInfoCompat.Builder(context, "pin_voice_memos_hub")
            .setShortLabel("Voice Memos")
            .setLongLabel("Open MyPhone Voice Memos")
            .setIcon(IconCompat.createWithResource(context, R.drawable.ic_phone_notification))
            .setIntent(
                Intent(context, MainActivity::class.java).apply {
                    action = MainActivity.ACTION_OPEN_VOICE_MEMOS
                    MainActivity.attachInternalToken(context, this)
                }
            )
            .build()
    }

    fun pinVoiceMemosHubToHomeScreen(
        context: Context,
        onFeedback: ((String) -> Unit)? = null,
    ): Boolean {
        val shortcut = buildPinnedVoiceMemosShortcut(context)
        return requestPinShortcutSafe(
            context = context,
            shortcut = shortcut,
            successMessage = "Pinned Voice Memos to Home screen",
            onFeedback = onFeedback,
        )
    }

    private fun requestPinShortcutSafe(
        context: Context,
        shortcut: ShortcutInfoCompat,
        successMessage: String,
        onFeedback: ((String) -> Unit)?,
    ): Boolean {
        val supported = runCatching {
            ShortcutManagerCompat.isRequestPinShortcutSupported(context)
        }.getOrDefault(false)
        if (!supported) {
            val msg = "Your launcher does not support pinning shortcuts"
            onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            return false
        }
        val requested = runCatching {
            ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
        }.getOrDefault(false)
        val msg = if (requested) successMessage else "Unable to pin shortcut on this launcher"
        onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        return requested
    }
}
