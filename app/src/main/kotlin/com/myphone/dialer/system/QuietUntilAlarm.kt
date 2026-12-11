package com.myphone.dialer.system

import android.app.AlarmManager
import android.content.Context
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.text.format.DateFormat
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.util.Date

/**
 * "Quiet until my alarm": Strict Focus Shield (unknown callers rejected, saved contacts can get the
 * auto-reply) until the next alarm in the Clock app, or 7:00 tomorrow morning when none is set.
 */
object QuietUntilAlarm {

    private val FALLBACK_WAKE = LocalTime.of(7, 0)

    /** The next alarm set by another app (MyPhone's own reminders don't count). */
    fun nextAlarmMillis(context: Context, nowMillis: Long = System.currentTimeMillis()): Long? = runCatchingLogged {
        val info = context.getSystemService(AlarmManager::class.java)?.nextAlarmClock ?: return@runCatchingLogged null
        val creator = info.showIntent?.creatorPackage
        if (creator == context.packageName) null else info.triggerTime.takeIf { it > nowMillis }
    }.getOrNull()

    /** Until when "Quiet until my alarm" would last. */
    fun quietUntilMillis(context: Context, nowMillis: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Long =
        nextAlarmMillis(context, nowMillis) ?: fallbackWakeMillis(nowMillis, zone)

    internal fun fallbackWakeMillis(nowMillis: Long, zone: ZoneId): Long {
        val now = Instant.ofEpochMilli(nowMillis).atZone(zone)
        var wake = now.toLocalDate().atTime(FALLBACK_WAKE).atZone(zone)
        if (!wake.isAfter(now)) wake = wake.plusDays(1)
        return wake.toInstant().toEpochMilli()
    }

    fun label(context: Context, untilMillis: Long): String =
        "Quiet until ${DateFormat.getTimeFormat(context).format(Date(untilMillis))}"

    /** Turns Strict Focus Shield on until the alarm; returns when it ends. */
    fun start(context: Context, nowMillis: Long = System.currentTimeMillis()): Long {
        val until = quietUntilMillis(context, nowMillis)
        val app = context.applicationContext as? MyPhoneApplication ?: return until
        runCatchingLogged {
            runBlocking(Dispatchers.IO) {
                app.container.settingsRepository.setStrictFocusShield(enabled = true, durationMillis = until - nowMillis, nowMillis = nowMillis)
            }
        }
        return until
    }

    fun stop(context: Context) {
        val app = context.applicationContext as? MyPhoneApplication ?: return
        runCatchingLogged {
            runBlocking(Dispatchers.IO) { app.container.settingsRepository.setStrictFocusShield(enabled = false) }
        }
    }
}

/** Quick Settings tile: "Quiet until 7:00" on / off. */
class QuietUntilAlarmTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refresh()
    }

    override fun onClick() {
        super.onClick()
        val toggle = {
            val app = applicationContext as? MyPhoneApplication
            if (app != null && !app.container.settingsRepository.readSnapshotBlocking().guestDialerModeEnabled) {
                if (app.container.settingsRepository.readSnapshotBlocking().isStrictFocusShieldActive()) {
                    QuietUntilAlarm.stop(this)
                } else {
                    QuietUntilAlarm.start(this)
                }
                refresh()
            }
        }
        if (isLocked) unlockAndRun(toggle) else toggle()
    }

    private fun refresh() {
        val tile = qsTile ?: return
        val app = applicationContext as? MyPhoneApplication ?: return
        val settings = app.container.settingsRepository.readSnapshotBlocking()
        val active = settings.isStrictFocusShieldActive()
        tile.label = getString(R.string.tile_quiet_until_alarm_label)
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (active) {
                QuietUntilAlarm.label(this, settings.strictFocusShieldUntilMillis).removePrefix("Quiet ")
            } else {
                QuietUntilAlarm.label(this, QuietUntilAlarm.quietUntilMillis(this)).removePrefix("Quiet ")
            }
        }
        tile.updateTile()
    }
}
