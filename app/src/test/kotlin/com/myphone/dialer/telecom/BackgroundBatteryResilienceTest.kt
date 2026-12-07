package com.myphone.dialer.telecom

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.os.PowerManager
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.domain.telecom.AutoRedialController
import com.myphone.dialer.domain.telecom.AutoRedialState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackgroundBatteryResilienceTest {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @After
    fun tearDown() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        AutoRedialController.cancel(context)
        SafeExitCallScheduler.cancel(context)
    }

    @Test
    fun autoRedialSchedulesAlarmWakeupAndSurvivesFreezeToDialExactlyOnce() {
        val dialed = mutableListOf<String>()
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        val nm = context.getSystemService(NotificationManager::class.java)
        ShadowAlarmManager.setCanScheduleExactAlarms(true)

        val started = AutoRedialController.start(
            rawNumber = "+919820012345",
            displayName = "Clinic Desk",
            maxAttempts = 3,
            intervalSeconds = 30,
            autoSpeakerOnConnect = true,
            context = context,
            onDial = { dialed += it },
        )
        assertTrue(started)
        assertEquals(listOf("+919820012345"), dialed)
        assertNotNull(AutoRedialAlarmScheduler.readPersistedState(context))
        assertTrue(
            "Ongoing Auto-Redial notification with Cancel action should be posted",
            shadowOf(nm).allNotifications.any { n ->
                n.actions?.any { it.title == "Cancel" } == true
            },
        )

        // Simulate unanswered disconnect -> schedules AlarmManager wakeup
        AutoRedialController.onCallDisconnected(
            disconnectedNumber = "+919820012345",
            wasEverConnected = false,
            defaultCountryIso = "IN",
            context = context,
        )
        val waitingState = AutoRedialController.state.value
        assertNotNull(waitingState)
        assertFalse(waitingState!!.isDialing)
        assertTrue(waitingState.nextAttemptAtMillis > System.currentTimeMillis())
        assertTrue(
            "AlarmManager must hold a scheduled Auto-Redial wakeup",
            shadowOf(alarmManager).nextScheduledAlarm != null ||
                alarmManager.nextAlarmClock != null,
        )

        // Simulate OS alarm wakeup firing via AutoRedialAlarmReceiver
        val receiver = AutoRedialAlarmReceiver()
        receiver.onReceive(context, Intent(AutoRedialAlarmScheduler.ACTION_NEXT_ATTEMPT))
        assertEquals(2, AutoRedialController.state.value?.currentAttempt)
        assertTrue(AutoRedialController.state.value?.isDialing == true)
        assertEquals(2, dialed.size)

        // Duplicate alarm delivery while already dialing must NOT double-dial
        receiver.onReceive(context, Intent(AutoRedialAlarmScheduler.ACTION_NEXT_ATTEMPT))
        assertEquals(2, dialed.size)

        // Cancel action from notification cancels alarm, state, and notification
        receiver.onReceive(context, Intent(AutoRedialAlarmScheduler.ACTION_CANCEL))
        assertNull(AutoRedialController.state.value)
        assertNull(AutoRedialAlarmScheduler.readPersistedState(context))
    }

    @Test
    fun autoRedialRestorePendingIfNeededRecoversValidWaitAndDropsStaleSession() {
        val now = System.currentTimeMillis()
        val futureState = AutoRedialState(
            targetNumber = "+919811122233",
            displayName = "Support",
            currentAttempt = 1,
            maxAttempts = 4,
            intervalSeconds = 20,
            autoSpeakerOnConnect = true,
            secondsUntilNextAttempt = 15,
            isDialing = false,
            nextAttemptAtMillis = now + 15_000L,
        )
        AutoRedialAlarmScheduler.persistState(context, futureState)
        assertTrue(AutoRedialController.restorePendingIfNeeded(context, nowMillis = now))
        assertEquals("+919811122233", AutoRedialController.state.value?.targetNumber)
        AutoRedialController.cancel(context)

        // Stale session (>5 min overdue) must be discarded rather than firing unexpectedly
        val staleState = futureState.copy(nextAttemptAtMillis = now - 10L * 60_000L)
        AutoRedialAlarmScheduler.persistState(context, staleState)
        assertFalse(AutoRedialController.restorePendingIfNeeded(context, nowMillis = now))
        assertNull(AutoRedialController.state.value)
        assertNull(AutoRedialAlarmScheduler.readPersistedState(context))
    }

    @Test
    fun directBatteryUnrestrictedAndExactAlarmAndOemIntentsAreSafeAcrossOems() {
        val pm = context.getSystemService(PowerManager::class.java)
        val am = context.getSystemService(AlarmManager::class.java)

        // When battery optimization is active, 1-tap ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS comes first
        shadowOf(pm).setIgnoringBatteryOptimizations(context.packageName, false)
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        val directIntents = DefaultDialerHelper.buildDirectBatteryUnrestrictedIntents(context)
        assertEquals(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, directIntents.first().action)
        assertEquals("package:${context.packageName}", directIntents.first().dataString)
        assertTrue(directIntents.any { it.action == Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS })

        // When already unrestricted, skip the request dialog intent and go to settings list/app details
        shadowOf(pm).setIgnoringBatteryOptimizations(context.packageName, true)
        val alreadyUnrestrictedIntents = DefaultDialerHelper.buildDirectBatteryUnrestrictedIntents(context)
        assertFalse(alreadyUnrestrictedIntents.any { it.action == Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS })

        // Exact alarm settings include ACTION_REQUEST_SCHEDULE_EXACT_ALARM on API 34
        val exactActions = DefaultDialerHelper.buildExactAlarmSettingsIntents(context).map { it.action }
        assertEquals(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, exactActions.first())
        assertTrue(Settings.ACTION_APPLICATION_DETAILS_SETTINGS in exactActions)

        // Clean AOSP/Pixel has no OEM Auto-Start screen; registering a Xiaomi activity enables detection
        assertFalse(DefaultDialerHelper.hasDedicatedOemAutoStartScreen(context))
        val xiaomiIntent = DefaultDialerHelper.buildOemAutoStartIntents(context).first()
        val resolveInfo = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                packageName = xiaomiIntent.component!!.packageName
                name = xiaomiIntent.component!!.className
            }
        }
        @Suppress("DEPRECATION")
        shadowOf(context.packageManager).addResolveInfoForIntent(xiaomiIntent, resolveInfo)
        assertTrue(DefaultDialerHelper.hasDedicatedOemAutoStartScreen(context))

        val status = DefaultDialerHelper.readBackgroundReliabilityStatus(context)
        assertTrue(status.batteryUnrestricted)
        assertFalse(status.backgroundRestricted)
        assertTrue(status.exactAlarmsAllowed)
        assertTrue(status.hasOemAutoStartScreen)
    }

    @Test
    fun safeExitResyncIfScheduledReRegistersFutureAlarmAndIgnoresExpired() {
        val now = System.currentTimeMillis()
        val scheduled = SafeExitCallScheduler.schedule(
            context = context,
            callerName = "Office",
            callerSubtitle = "Mobile",
            delaySeconds = 60,
            nowMillis = now,
        )
        assertNotNull(scheduled)
        assertTrue(SafeExitCallScheduler.resyncIfScheduled(context, nowMillis = now + 5_000L))
        assertFalse(SafeExitCallScheduler.resyncIfScheduled(context, nowMillis = now + 120_000L))
    }
}
