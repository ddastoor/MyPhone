package com.myphone.dialer.system

import android.content.Context
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.R
import com.myphone.dialer.widget.FollowUpWidgetProvider
import com.myphone.dialer.widget.SpeedDialWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

/**
 * Quick Settings Tile toggling 60-minute Strict Focus / Unknown Shield mode.
 */
class SpamShieldTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        val app = applicationContext as? MyPhoneApplication ?: return
        val active = app.container.settingsRepository.readSnapshotBlocking().isStrictFocusShieldActive()
        applyTileState(qsTile, active)
    }

    override fun onClick() {
        super.onClick()
        val runAction = {
            val app = applicationContext as? MyPhoneApplication
            if (app != null) {
                val settings = app.container.settingsRepository.readSnapshotBlocking()
                if (!settings.guestDialerModeEnabled) {
                    val currentlyActive = settings.isStrictFocusShieldActive()
                    val nextActive = !currentlyActive
                    applyTileState(qsTile, nextActive)
                    val appContext = applicationContext
                    runCatchingLogged {
                        // Synchronous but on IO: DataStore runs an edit in its caller's context, so an edit
                        // launched on Main deadlocks whenever the main thread is blocked; quick double taps
                        // must also each see the previous toggle.
                        runBlocking(Dispatchers.IO) {
                            app.container.settingsRepository.setStrictFocusShield(
                                enabled = nextActive,
                                durationMillis = STRICT_SHIELD_DURATION_MILLIS,
                            )
                        }
                    }
                    AppShortcutsPublisher.publish(appContext)
                    SpeedDialWidgetProvider.updateAll(appContext)
                    FollowUpWidgetProvider.updateAll(appContext)
                }
            }
        }
        if (isLocked) {
            unlockAndRun(runAction)
        } else {
            runAction()
        }
    }

    override fun onDestroy() {
        runCatchingLogged { super.onDestroy() }
    }

    private fun applyTileState(tile: Tile?, active: Boolean) {
        if (tile == null) return
        tile.label = getString(R.string.tile_spam_shield_label)
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (active) "Strict Focus ON" else "Off"
        }
        runCatchingLogged { tile.updateTile() }
    }

    companion object {
        const val STRICT_SHIELD_DURATION_MILLIS = 60L * 60_000L

        fun updateTileStateForContext(context: Context, tile: Tile?, active: Boolean) {
            if (tile == null) return
            tile.label = context.getString(R.string.tile_spam_shield_label)
            tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = if (active) "Strict Focus ON" else "Off"
            }
            runCatchingLogged { tile.updateTile() }
        }
    }
}
