package com.myphone.dialer.system

import android.content.Context
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.R
import com.myphone.dialer.domain.telecom.WorkSimQuietEvaluator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

/**
 * Quick Settings Tile toggling manual Work SIM Quiet mode on or off so Work SIM
 * calls stay silent outside work hours while Personal SIM, VIPs, and Emergency ring normally.
 */
class WorkSimQuietTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        val app = applicationContext as? MyPhoneApplication ?: return
        val settings = app.container.settingsRepository.readSnapshotBlocking()
        updateTileStateForContext(
            context = applicationContext,
            tile = qsTile,
            active = WorkSimQuietEvaluator.isWorkSimQuietActive(settings),
            manualEnabled = settings.workSimQuietManualEnabled,
            simLabel = settings.workSimLabel,
        )
    }

    override fun onClick() {
        super.onClick()
        val runAction = {
            val app = applicationContext as? MyPhoneApplication
            if (app != null) {
                val settings = app.container.settingsRepository.readSnapshotBlocking()
                if (!settings.guestDialerModeEnabled) {
                    val hasWorkSim = settings.workSimAccountId.isNotBlank() || settings.workSimLabel.isNotBlank()
                    if (!hasWorkSim) {
                        updateTileStateForContext(
                            context = applicationContext,
                            tile = qsTile,
                            active = false,
                            manualEnabled = false,
                            simLabel = "",
                        )
                    } else {
                        val nextManual = !settings.workSimQuietManualEnabled
                        runCatchingLogged {
                            // Synchronous on IO (see SpamShieldTileService): no Main-context DataStore edit.
                            runBlocking(Dispatchers.IO) {
                                app.container.settingsRepository.setWorkSimQuietManualEnabled(nextManual)
                            }
                        }
                        val updated = settings.copy(workSimQuietManualEnabled = nextManual)
                        updateTileStateForContext(
                            context = applicationContext,
                            tile = qsTile,
                            active = WorkSimQuietEvaluator.isWorkSimQuietActive(updated),
                            manualEnabled = nextManual,
                            simLabel = updated.workSimLabel,
                        )
                    }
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
        fun updateTileStateForContext(
            context: Context,
            tile: Tile?,
            active: Boolean,
            manualEnabled: Boolean,
            simLabel: String = "",
        ) {
            if (tile == null) return
            tile.label = context.getString(R.string.tile_work_sim_quiet_label)
            tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val simPrefix = simLabel.trim().takeIf { it.isNotEmpty() }?.let { "$it • " }.orEmpty()
                tile.subtitle = when {
                    active && manualEnabled -> "${simPrefix}Silenced"
                    active -> "${simPrefix}Schedule"
                    simLabel.isNotBlank() -> simLabel.trim()
                    else -> "Select SIM"
                }
            }
            runCatchingLogged { tile.updateTile() }
        }
    }
}
