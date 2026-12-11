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
 * Quick Settings Tile toggling a 30-minute Delivery / Ride Pass on or off so
 * delivery drivers and cab bridge numbers ring through without opening MyPhone.
 */
class DeliveryPassTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        val app = applicationContext as? MyPhoneApplication ?: return
        val settings = app.container.settingsRepository.readSnapshotBlocking()
        updateTileStateForContext(
            context = applicationContext,
            tile = qsTile,
            active = settings.isDeliveryPassActive(),
            remainingMinutes = settings.deliveryPassRemainingMinutes(),
        )
    }

    override fun onClick() {
        super.onClick()
        val runAction = {
            val app = applicationContext as? MyPhoneApplication
            if (app != null) {
                val settings = app.container.settingsRepository.readSnapshotBlocking()
                if (!settings.guestDialerModeEnabled) {
                    val nextActive = !settings.isDeliveryPassActive()
                    val remaining = if (nextActive) 30 else 0
                    updateTileStateForContext(
                        context = applicationContext,
                        tile = qsTile,
                        active = nextActive,
                        remainingMinutes = remaining,
                    )
                    val appContext = applicationContext
                    runCatchingLogged {
                        // Synchronous on IO (see SpamShieldTileService): no Main-context DataStore edit.
                        runBlocking(Dispatchers.IO) {
                            app.container.settingsRepository.setDeliveryPass(
                                enabled = nextActive,
                                durationMillis = DEFAULT_PASS_DURATION_MILLIS,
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

    companion object {
        const val DEFAULT_PASS_DURATION_MILLIS = 30L * 60_000L

        fun updateTileStateForContext(
            context: Context,
            tile: Tile?,
            active: Boolean,
            remainingMinutes: Int = 30,
        ) {
            if (tile == null) return
            tile.label = context.getString(R.string.tile_delivery_pass_label)
            tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = if (active) {
                    val mins = remainingMinutes.coerceAtLeast(1)
                    "${mins}m left"
                } else {
                    "30m pass"
                }
            }
            runCatchingLogged { tile.updateTile() }
        }
    }
}
