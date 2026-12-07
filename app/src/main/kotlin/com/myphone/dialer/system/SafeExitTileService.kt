package com.myphone.dialer.system

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.telecom.SafeExitCallScheduler

/**
 * Quick Settings Tile for 1-tap discreet Safe Exit / Fake Incoming Call scheduling.
 * - Tap when inactive: schedules simulated incoming call with saved caller name & delay.
 * - Tap when armed: cancels pending Safe Exit call cleanly.
 */
class SafeExitTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        syncTileState()
    }

    override fun onClick() {
        super.onClick()
        val runAction = {
            val app = application as? MyPhoneApplication
            if (app != null) {
                val settings = app.container.settingsRepository.readSnapshotBlocking()
                if (!settings.guestDialerModeEnabled) {
                    val pending = SafeExitCallScheduler.getScheduledState(app)
                    if (pending != null) {
                        SafeExitCallScheduler.cancel(app)
                        Toast.makeText(app, "Safe Exit call cancelled", Toast.LENGTH_SHORT).show()
                    } else {
                        val delaySec = settings.safeExitDelaySeconds.coerceIn(5, 600)
                        val callerName = settings.safeExitCallerName.ifBlank { "Office" }
                        val scheduled = SafeExitCallScheduler.schedule(
                            context = app,
                            callerName = callerName,
                            callerSubtitle = "Mobile",
                            delaySeconds = delaySec,
                        )
                        if (scheduled != null) {
                            Toast.makeText(
                                app,
                                "Safe Exit call from $callerName in ${delaySec}s",
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    }
                    syncTileState()
                }
            }
        }
        if (isLocked) {
            unlockAndRun(runAction)
        } else {
            runAction()
        }
    }

    private fun syncTileState() {
        val tile = qsTile ?: return
        val app = application as? MyPhoneApplication ?: return
        val pending = SafeExitCallScheduler.getScheduledState(app)
        val settings = app.container.settingsRepository.readSnapshotBlocking()
        tile.state = if (pending != null) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = "Safe Exit"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (pending != null) {
                "${pending.callerName} • ${pending.remainingSeconds()}s"
            } else {
                "${settings.safeExitCallerName.ifBlank { "Office" }} • ${settings.safeExitDelaySeconds}s"
            }
        }
        tile.updateTile()
    }
}
