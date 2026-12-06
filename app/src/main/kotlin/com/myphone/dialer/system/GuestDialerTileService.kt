package com.myphone.dialer.system

import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.myphone.dialer.MainActivity
import com.myphone.dialer.MyPhoneApplication
import kotlinx.coroutines.runBlocking

/**
 * Quick Settings Tile for 1-tap Guest Dialer Mode.
 * - Turning ON immediately enables Guest Dialer Mode (hides Recents/Contacts/Notes/Ledger).
 * - Turning OFF opens MyPhone so fingerprint/PIN verification can unlock cleanly.
 */
class GuestDialerTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        syncTileState()
    }

    override fun onClick() {
        super.onClick()
        val app = application as? MyPhoneApplication ?: return
        val currentlyActive = app.container.settingsRepository.readSnapshotBlocking().guestDialerModeEnabled
        if (!currentlyActive) {
            runBlocking {
                app.container.settingsRepository.setGuestDialerModeEnabled(true)
            }
            syncTileState()
        } else {
            // Require in-app unlock via BiometricPrompt instead of bypassing lock from shade
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            runCatching {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
        }
    }

    private fun syncTileState() {
        val tile = qsTile ?: return
        val app = application as? MyPhoneApplication ?: return
        val active = app.container.settingsRepository.readSnapshotBlocking().guestDialerModeEnabled
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = "Guest Dialer"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (active) "Locked • Dialpad only" else "Tap to lock"
        }
        tile.updateTile()
    }
}
