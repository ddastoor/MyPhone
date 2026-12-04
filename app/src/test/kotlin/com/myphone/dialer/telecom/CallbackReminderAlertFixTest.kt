package com.myphone.dialer.telecom

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Vibrator
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.data.CallbackReminder
import com.myphone.dialer.data.CallbackReminderStatus
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.domain.calllog.RecentsFilter
import com.myphone.dialer.ui.MainPhoneScreen
import com.myphone.dialer.ui.MainViewModel
import com.myphone.dialer.ui.tabs.RecentsScreen
import com.myphone.dialer.ui.theme.MyPhoneTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CallbackReminderAlertFixTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `AndroidManifest declares exact alarm and boot permissions plus non-exported ReminderReceiver and exported BootReceiver`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pm = context.packageManager
        val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()),
            )
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        }
        val requested = pkgInfo.requestedPermissions?.toSet().orEmpty()
        assertFalse("Manifest must never request INTERNET", Manifest.permission.INTERNET in requested)
        assertFalse("Manifest must never request QUERY_ALL_PACKAGES", Manifest.permission.QUERY_ALL_PACKAGES in requested)
        assertTrue(Manifest.permission.USE_EXACT_ALARM in requested)
        // SCHEDULE_EXACT_ALARM declares maxSdkVersion=32; USE_EXACT_ALARM handles API 33+
        if (Build.VERSION.SDK_INT <= 32) {
            assertTrue(Manifest.permission.SCHEDULE_EXACT_ALARM in requested)
        }
        assertTrue(Manifest.permission.RECEIVE_BOOT_COMPLETED in requested)
        assertTrue(Manifest.permission.POST_NOTIFICATIONS in requested)

        val receiverInfo = pm.getReceiverInfo(ComponentName(context, CallbackReminderReceiver::class.java), 0)
        assertFalse("CallbackReminderReceiver must remain exported=false", receiverInfo.exported)

        val bootInfo = pm.getReceiverInfo(ComponentName(context, CallbackReminderBootReceiver::class.java), 0)
        assertTrue("CallbackReminderBootReceiver must be exported=true", bootInfo.exported)

        val bootResolved = pm.queryBroadcastReceivers(Intent(Intent.ACTION_BOOT_COMPLETED), 0)
        assertTrue(bootResolved.any { it.activityInfo.name == CallbackReminderBootReceiver::class.java.name })

        val replacedResolved = pm.queryBroadcastReceivers(Intent(Intent.ACTION_MY_PACKAGE_REPLACED), 0)
        assertTrue(replacedResolved.any { it.activityInfo.name == CallbackReminderBootReceiver::class.java.name })
    }

    @Test
    fun `CallbackReminderScheduler schedules exact AlarmClockInfo when allowed and falls back cleanly otherwise`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        val triggerAt = System.currentTimeMillis() + 600_000L
        val reminder = CallbackReminder(
            id = 501L,
            phoneKey = "+919820417392",
            phoneNumber = "+919820417392",
            displayName = "Khushnaz",
            noteText = "Call back",
            remindAtMillis = triggerAt,
            createdAtMillis = System.currentTimeMillis(),
            updatedAtMillis = System.currentTimeMillis(),
        )

        try {
            ShadowAlarmManager.setCanScheduleExactAlarms(true)
            assertTrue(CallbackReminderScheduler.schedule(context, reminder))
            val nextClock = alarmManager.nextAlarmClock
            assertNotNull("Expected AlarmClockInfo when canScheduleExactAlarms=true", nextClock)
            assertEquals(triggerAt, nextClock!!.triggerTime)

            CallbackReminderScheduler.cancel(context, reminder.id)
            assertTrue(shadowOf(alarmManager).scheduledAlarms.isEmpty())

            ShadowAlarmManager.setCanScheduleExactAlarms(false)
            assertTrue(CallbackReminderScheduler.schedule(context, reminder))
            assertTrue(shadowOf(alarmManager).scheduledAlarms.isNotEmpty())
        } finally {
            ShadowAlarmManager.setCanScheduleExactAlarms(false)
            CallbackReminderScheduler.cancel(context, reminder.id)
        }
    }

    @Test
    fun `syncPendingReminders and CallbackReminderBootReceiver alert overdue reminders once and re-arm snoozed reminders`() {
        val app = ApplicationProvider.getApplicationContext<MyPhoneApplication>()
        val repo = app.container.callbackRemindersRepository
        val nm = app.getSystemService(NotificationManager::class.java)
        val alarmManager = app.getSystemService(AlarmManager::class.java)
        shadowOf(app.getSystemService(Vibrator::class.java)).setHasVibrator(true)

        val now = System.currentTimeMillis()
        val overdue = repo.scheduleReminder(
            phoneNumber = "+919820417392",
            displayName = "Khushnaz",
            noteText = "Missed 7:30 PM",
            remindAtMillis = now - 9L * 60_000L,
            defaultCountryIso = "IN",
        )!!
        val future = repo.scheduleReminder(
            phoneNumber = "+14155550101",
            displayName = "Alice",
            noteText = "Evening call",
            remindAtMillis = now + 45L * 60_000L,
            defaultCountryIso = "US",
        )!!

        try {
            CallbackReminderScheduler.clearAlerted(app, overdue.id)
            CallbackReminderScheduler.clearAlerted(app, future.id)
            nm.cancelAll()
            while (shadowOf(alarmManager).scheduledAlarms.isNotEmpty()) {
                val a = shadowOf(alarmManager).peekNextScheduledAlarm() ?: break
                val op = a.operation
                if (op != null) {
                    alarmManager.cancel(op)
                } else {
                    break
                }
            }

            // Boot / upgrade receiver catches up overdue reminder and re-schedules future reminder
            CallbackReminderBootReceiver().onReceive(app, Intent(Intent.ACTION_MY_PACKAGE_REPLACED))

            assertTrue(CallbackReminderScheduler.hasAlerted(app, overdue.id, overdue.remindAtMillis))
            assertFalse(CallbackReminderScheduler.hasAlerted(app, future.id, future.remindAtMillis))
            assertEquals(1, shadowOf(nm).allNotifications.size)
            assertTrue(shadowOf(alarmManager).scheduledAlarms.any { it.triggerAtMs >= now + 40L * 60_000L })

            // Subsequent sync must not duplicate notification for the same overdue timestamp
            nm.cancelAll()
            CallbackReminderScheduler.syncPendingReminders(app, repo, nowMillis = now)
            assertEquals(0, shadowOf(nm).allNotifications.size)

            // Snoozing clears previous alert mark; once new snoozed timestamp becomes due, it alerts again
            val snoozed = repo.snoozeReminder(overdue.id, snoozeMinutes = 15)!!
            CallbackReminderScheduler.clearAlerted(app, overdue.id)
            val futureNow = snoozed.remindAtMillis + 5_000L
            CallbackReminderScheduler.syncPendingReminders(app, repo, nowMillis = futureNow)
            assertEquals(1, shadowOf(nm).allNotifications.size)
        } finally {
            CallbackReminderScheduler.cancel(app, overdue.id)
            CallbackReminderScheduler.cancel(app, future.id)
            CallNotificationManager.cancelCallbackReminderNotification(app, overdue.id)
            CallNotificationManager.cancelCallbackReminderNotification(app, future.id)
            repo.deleteReminder(overdue.id)
            repo.deleteReminder(future.id)
            nm.cancelAll()
        }
    }

    @Test
    fun `ActiveRemindersSection labels overdue reminders`() {
        val now = System.currentTimeMillis()
        val overdueReminder = CallbackReminder(
            id = 777L,
            phoneKey = "+919820417392",
            phoneNumber = "+919820417392",
            displayName = "Khushnaz",
            noteText = "Follow up",
            remindAtMillis = now - 9L * 60_000L,
            status = CallbackReminderStatus.PENDING,
            createdAtMillis = now - 600_000L,
            updatedAtMillis = now - 600_000L,
        )

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                RecentsScreen(
                    groupedCalls = emptyList(),
                    activeFilter = RecentsFilter.ALL,
                    onSelectFilter = {},
                    onCallNumber = {},
                    onMessageNumber = {},
                    onEditBeforeCall = {},
                    onCreateContact = {},
                    onBlockWithPattern = {},
                    onDeleteCallEntry = {},
                    activeReminders = listOf(overdueReminder),
                )
            }
        }
        composeRule.onNodeWithTag("recents_reminder_item_777").assertIsDisplayed()
        composeRule.onNodeWithText("Overdue", substring = true).assertIsDisplayed()
    }

    @Test
    fun `MainPhoneScreen shows due reminder dialog on alert with Snooze and Done actions`() {
        val app = ApplicationProvider.getApplicationContext<MyPhoneApplication>()
        val repo = app.container.callbackRemindersRepository
        val nm = app.getSystemService(NotificationManager::class.java)
        val now = System.currentTimeMillis()
        val vm = MainViewModel(app)
        val scheduled = repo.scheduleReminder(
            phoneNumber = "+919820417392",
            displayName = "Khushnaz",
            noteText = "Call back about plans",
            remindAtMillis = now + 3_600_000L,
            defaultCountryIso = "IN",
        )!!
        try {
            composeRule.setContent {
                MyPhoneTheme(dynamicColor = false) {
                    MainPhoneScreen(
                        viewModel = vm,
                        onRequestDefaultDialer = {},
                        onRequestCallScreeningRole = {},
                    )
                }
            }
            composeRule.runOnIdle {
                CallbackReminderScheduler.dispatchReminderAlert(app, scheduled, forceNotify = true)
            }
            composeRule.onNodeWithTag("callback_reminder_due_dialog").assertIsDisplayed()
            composeRule.onNodeWithText("Call back Khushnaz", substring = true).assertIsDisplayed()

            composeRule.onNodeWithTag("callback_due_snooze_button").performClick()
            composeRule.onNodeWithTag("callback_reminder_due_dialog").assertDoesNotExist()
            val afterSnooze = repo.getReminderById(scheduled.id)!!
            assertTrue(afterSnooze.remindAtMillis >= now + 10L * 60_000L)

            composeRule.runOnIdle {
                CallbackReminderScheduler.dispatchReminderAlert(app, afterSnooze, forceNotify = true)
            }
            composeRule.onNodeWithTag("callback_reminder_due_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("callback_due_done_button").performClick()
            assertEquals(CallbackReminderStatus.COMPLETED, repo.getReminderById(scheduled.id)?.status)
        } finally {
            CallbackReminderScheduler.cancel(app, scheduled.id)
            CallNotificationManager.cancelCallbackReminderNotification(app, scheduled.id)
            repo.deleteReminder(scheduled.id)
            nm.cancelAll()
        }
    }
}
