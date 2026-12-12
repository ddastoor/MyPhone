package com.myphone.dialer.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.myphone.dialer.MainActivity
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.R
import com.myphone.dialer.ui.PhoneTab
import com.myphone.dialer.system.runCatchingLogged
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Home screen widget showing pending Callback Reminders and overdue Stay-in-Touch contacts.
 */
class FollowUpWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        // Counting overdue contacts reads the database: do it off the main thread.
        val appContext = context.applicationContext
        val pendingResult = runCatchingLogged { goAsync() }.getOrNull()
        val work = {
            // A widget update can start MyPhone cold: load contacts and Recents first, or the
            // overdue count would read empty lists.
            (appContext as? MyPhoneApplication)?.container?.let { c ->
                runCatchingLogged {
                    c.contactsRepository.ensureLoaded()
                    c.callLogRepository.ensureLoaded()
                }
            }
            val views = buildRemoteViews(appContext)
            for (appWidgetId in appWidgetIds) {
                runCatchingLogged { appWidgetManager.updateAppWidget(appWidgetId, views) }
            }
        }
        if (pendingResult == null) {
            work()
        } else {
            widgetScope.launch {
                try {
                    work()
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    companion object {
        private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        /** Refreshes the widget on a background thread (callers on the main thread use this). */
        fun updateAllAsync(context: Context) {
            val appContext = context.applicationContext
            widgetScope.launch { updateAll(appContext) }
        }

        fun buildRemoteViews(context: Context): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_followup)
            val app = context.applicationContext as? MyPhoneApplication
            val isGuestMode = app?.container?.settingsRepository?.readSnapshotBlocking()
                ?.guestDialerModeEnabled == true

            if (isGuestMode) {
                views.setTextViewText(R.id.widget_followup_summary, "Guest Dialer active")
                views.setTextViewText(R.id.widget_followup_detail, "Follow-ups hidden while locked")
                val openIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                val pi = PendingIntent.getActivity(
                    context,
                    201,
                    openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                views.setOnClickPendingIntent(R.id.widget_followup_root, pi)
                return views
            }

            var pendingCount = 0
            var overdueCount = 0
            var detailLine = "All caught up — tap to open MyPhone"

            if (app != null) {
                val reminders = runCatchingLogged {
                    app.container.callbackRemindersRepository.getActiveRemindersSnapshot()
                }.getOrDefault(emptyList())
                pendingCount = reminders.size

                val contacts = app.container.contactsRepository.contactsFlow.value
                val callLogs = app.container.callLogRepository.callLogsFlow.value
                val iso = app.container.settingsRepository.resolveDefaultCountryIso()
                val hasAnyCadence = runCatchingLogged {
                    app.container.stayInTouchRepository.getAllRecordsSnapshot().isNotEmpty()
                }.getOrDefault(false)
                overdueCount = if (!hasAnyCadence) 0 else runCatchingLogged {
                    contacts.count { contact ->
                        app.container.stayInTouchRepository.computeStatusForContact(
                            contact = contact,
                            callLogs = callLogs,
                            defaultCountryIso = iso,
                        ).isOverdue
                    }
                }.getOrDefault(0)

                val firstReminder = reminders.firstOrNull()
                if (firstReminder != null) {
                    val who = firstReminder.displayName.takeIf { it.isNotBlank() } ?: firstReminder.phoneNumber
                    detailLine = "Next: $who"
                } else if (overdueCount > 0) {
                    detailLine = "$overdueCount stay-in-touch contact(s) due"
                }
            }

            views.setTextViewText(
                R.id.widget_followup_summary,
                "$pendingCount reminders • $overdueCount overdue",
            )
            views.setTextViewText(R.id.widget_followup_detail, detailLine)

            val openIntent = Intent(context, MainActivity::class.java).apply {
                putExtra(MainActivity.EXTRA_OPEN_TAB, PhoneTab.RECENTS.name)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pi = PendingIntent.getActivity(
                context,
                201,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_followup_root, pi)
            return views
        }

        fun updateAll(context: Context) {
            runCatchingLogged {
                val manager = AppWidgetManager.getInstance(context) ?: return
                val ids = manager.getAppWidgetIds(ComponentName(context, FollowUpWidgetProvider::class.java))
                if (ids.isEmpty()) return
                val views = buildRemoteViews(context)
                for (id in ids) {
                    manager.updateAppWidget(id, views)
                }
            }
        }
    }
}
