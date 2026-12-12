package com.myphone.dialer.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.myphone.dialer.MainActivity
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.R
import com.myphone.dialer.domain.telecom.DialUriBuilder
import com.myphone.dialer.system.runCatchingLogged

/**
 * Home screen widget displaying Speed-Dial / top Favorite contacts for 1-tap dialing.
 */
class SpeedDialWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        // Off the main thread: a widget update can start MyPhone cold, and favorites come from the
        // contacts list, which has to be loaded first (else the widget would show none).
        val appContext = context.applicationContext
        val pendingResult = runCatchingLogged { goAsync() }.getOrNull()
        val work = {
            (appContext as? MyPhoneApplication)?.container?.let { c ->
                runCatchingLogged { c.contactsRepository.ensureLoaded() }
            }
            val views = buildRemoteViews(appContext)
            for (appWidgetId in appWidgetIds) {
                runCatchingLogged { appWidgetManager.updateAppWidget(appWidgetId, views) }
            }
        }
        if (pendingResult == null) {
            work()
        } else {
            Thread {
                try {
                    work()
                } finally {
                    pendingResult.finish()
                }
            }.apply { name = "speed-dial-widget" }.start()
        }
    }

    companion object {
        fun buildRemoteViews(context: Context): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_speed_dial)
            val app = context.applicationContext as? MyPhoneApplication
            val isGuestMode = app?.container?.settingsRepository?.readSnapshotBlocking()
                ?.guestDialerModeEnabled == true

            val entries = if (app != null && !isGuestMode) {
                val speedDials = runCatchingLogged {
                    app.container.speedDialRepository.getSpeedDialsSnapshot().values
                        .sortedBy { it.digit }
                        .map { entry ->
                            val name = entry.displayLabel.takeIf { it.isNotBlank() } ?: entry.phoneNumber
                            "${entry.digit} • $name" to entry.phoneNumber
                        }
                }.getOrDefault(emptyList())
                val favorites = runCatchingLogged {
                    app.container.contactsRepository.contactsFlow.value
                        .filter { it.isFavorite && it.primaryNumber.isNotBlank() }
                        .map { it.displayName to it.primaryNumber }
                }.getOrDefault(emptyList())
                (speedDials + favorites).distinctBy { it.second }.take(3)
            } else {
                emptyList()
            }

            val slotIds = listOf(
                R.id.widget_speed_dial_slot_1,
                R.id.widget_speed_dial_slot_2,
                R.id.widget_speed_dial_slot_3,
            )

            val dialpadIntent = Intent(context, MainActivity::class.java).apply {
                action = MainActivity.ACTION_OPEN_DIALPAD
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val dialpadPi = PendingIntent.getActivity(
                context,
                199,
                dialpadIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            if (isGuestMode) {
                views.setTextViewText(R.id.widget_speed_dial_slot_1, "Guest Dialer active — tap to open dialpad")
                views.setViewVisibility(R.id.widget_speed_dial_slot_1, View.VISIBLE)
                views.setOnClickPendingIntent(R.id.widget_speed_dial_slot_1, dialpadPi)
                views.setViewVisibility(R.id.widget_speed_dial_slot_2, View.GONE)
                views.setViewVisibility(R.id.widget_speed_dial_slot_3, View.GONE)
            } else if (entries.isEmpty()) {
                views.setTextViewText(R.id.widget_speed_dial_slot_1, "Add speed dials or favorites")
                views.setViewVisibility(R.id.widget_speed_dial_slot_1, View.VISIBLE)
                views.setOnClickPendingIntent(R.id.widget_speed_dial_slot_1, dialpadPi)
                views.setViewVisibility(R.id.widget_speed_dial_slot_2, View.GONE)
                views.setViewVisibility(R.id.widget_speed_dial_slot_3, View.GONE)
            } else {
                slotIds.forEachIndexed { idx, viewId ->
                    val item = entries.getOrNull(idx)
                    if (item == null) {
                        views.setViewVisibility(viewId, View.GONE)
                    } else {
                        views.setViewVisibility(viewId, View.VISIBLE)
                        views.setTextViewText(viewId, item.first)
                        val dialIntent = Intent(Intent.ACTION_DIAL, DialUriBuilder.buildTelUri(item.second)).apply {
                            setClass(context, MainActivity::class.java)
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                        }
                        val pi = PendingIntent.getActivity(
                            context,
                            100 + idx,
                            dialIntent,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                        )
                        views.setOnClickPendingIntent(viewId, pi)
                    }
                }
            }

            views.setOnClickPendingIntent(R.id.widget_speed_dial_open, dialpadPi)
            return views
        }

        fun updateAll(context: Context) {
            runCatchingLogged {
                val manager = AppWidgetManager.getInstance(context) ?: return
                val ids = manager.getAppWidgetIds(ComponentName(context, SpeedDialWidgetProvider::class.java))
                if (ids.isEmpty()) return
                val views = buildRemoteViews(context)
                for (id in ids) {
                    manager.updateAppWidget(id, views)
                }
            }
        }
    }
}
