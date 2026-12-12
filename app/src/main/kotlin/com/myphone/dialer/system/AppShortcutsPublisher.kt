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
    private const val VOICE_MEMOS_SHORTCUT_ID = "pin_voice_memos_hub"

    /**
     * @param guestModeOverride the Guest Dialer Mode value just written (DataStore may not have emitted it yet).
     */
    fun buildShortcuts(context: Context, guestModeOverride: Boolean? = null): List<ShortcutInfoCompat> {
        val app = context.applicationContext as? MyPhoneApplication
        // The real settings (not the defaults shown before they load): Guest mode must hide contacts.
        val currentSettings = app?.container?.settingsRepository?.readSnapshotBlocking()
        val shieldActive = currentSettings?.isStrictFocusShieldActive() ?: false
        val guestMode = guestModeOverride ?: currentSettings?.guestDialerModeEnabled ?: false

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

        // Guest Dialer Mode hides contacts everywhere else; the launcher long-press menu must not
        // reveal favorites, speed dials or the shield toggle to whoever is holding the phone.
        if (guestMode) return list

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
            val speedDials = runCatchingLogged {
                app.container.speedDialRepository.getSpeedDialsSnapshot().values
                    .sortedBy { it.digit }
                    .map { entry ->
                        val label = entry.displayLabel.takeIf { it.isNotBlank() } ?: entry.phoneNumber
                        "speed_${entry.digit}" to (label to entry.phoneNumber)
                    }
            }.getOrDefault(emptyList())

            val favorites = runCatchingLogged {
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

    fun publish(context: Context, guestModeOverride: Boolean? = null): Boolean {
        return runCatchingLogged {
            val shortcuts = buildShortcuts(context, guestModeOverride)
            ShortcutManagerCompat.setDynamicShortcuts(context, shortcuts)
            refreshPinnedVoiceMemosShortcut(context)
            true
        }.getOrDefault(false)
    }

    /**
     * A pinned Voice Memos shortcut carries the per-install internal token; after "Clear storage" or a
     * restore that token changes, so re-issue the pinned shortcut with the current one (no-op if not pinned).
     */
    fun refreshPinnedVoiceMemosShortcut(context: Context) {
        runCatchingLogged {
            val pinned = ShortcutManagerCompat.getShortcuts(context, ShortcutManagerCompat.FLAG_MATCH_PINNED)
            if (pinned.any { it.id == VOICE_MEMOS_SHORTCUT_ID }) {
                ShortcutManagerCompat.updateShortcuts(context, listOf(buildPinnedVoiceMemosShortcut(context)))
            }
        }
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
            successMessage = "Adding ${displayName.trim().ifEmpty { phoneNumber }} to your Home screen",
            onFeedback = onFeedback,
        )
    }

    fun buildPinnedVoiceMemosShortcut(context: Context): ShortcutInfoCompat {
        return ShortcutInfoCompat.Builder(context, VOICE_MEMOS_SHORTCUT_ID)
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
            successMessage = "Adding Voice Memos to your Home screen",
            onFeedback = onFeedback,
        )
    }

    private fun requestPinShortcutSafe(
        context: Context,
        shortcut: ShortcutInfoCompat,
        successMessage: String,
        onFeedback: ((String) -> Unit)?,
    ): Boolean {
        val supported = runCatchingLogged {
            ShortcutManagerCompat.isRequestPinShortcutSupported(context)
        }.getOrDefault(false)
        if (!supported) {
            val msg = "Your launcher does not support pinning shortcuts"
            onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            return false
        }
        val requested = runCatchingLogged {
            ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
        }.getOrDefault(false)
        // The launcher may still ask to confirm, and Xiaomi phones silently drop it unless MyPhone's
        // "Home screen shortcuts" permission is on: don't claim it's already there.
        val msg = when {
            !requested -> "Unable to pin shortcut on this launcher"
            com.myphone.dialer.telecom.DefaultDialerHelper.isXiaomiFamily() ->
                "$successMessage. If it doesn't appear, allow \"Home screen shortcuts\" for MyPhone in Settings."
            else -> "$successMessage. Confirm on your launcher if asked."
        }
        onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        return requested
    }
}
