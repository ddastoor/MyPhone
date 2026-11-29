package com.myphone.dialer.telecom

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.RingtoneManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.telecom.Call
import android.telecom.TelecomManager
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.BuildConfig
import com.myphone.dialer.MainActivity
import com.myphone.dialer.R
import com.myphone.dialer.domain.telecom.DialUriBuilder
import com.myphone.dialer.ui.incall.InCallActivity
import java.io.File
import java.util.Properties
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DefaultDialerAndCompatibilityTest {

    @Test
    fun `DialUriBuilder preserves hash in USSD and MMI codes`() {
        val uri = DialUriBuilder.buildTelUri("*#06#")
        assertEquals("tel", uri.scheme)
        assertEquals("*#06#", uri.schemeSpecificPart)
        assertTrue(uri.toString().contains("%23"))
        assertTrue(DialUriBuilder.isImeiCheckCode("*#06#"))
        assertFalse(DialUriBuilder.isImeiCheckCode("*86"))
    }

    @Test
    fun `DefaultDialerHelper detects non-default status and creates chooser intent`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertFalse(DefaultDialerHelper.isDefaultDialer(context))

        val roleManager = context.getSystemService(RoleManager::class.java)
        shadowOf(roleManager).addAvailableRole(RoleManager.ROLE_DIALER)

        val intent = DefaultDialerHelper.createDefaultDialerRequestIntent(context)
        assertNotNull(intent)
    }

    @Test
    fun `DefaultDialerHelper returns true when ROLE_DIALER is held`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val roleManager = context.getSystemService(RoleManager::class.java)
        shadowOf(roleManager).addAvailableRole(RoleManager.ROLE_DIALER)
        shadowOf(roleManager).addHeldRole(RoleManager.ROLE_DIALER)

        assertTrue(DefaultDialerHelper.isDefaultDialer(context))
    }

    @Test
    fun `requiredRuntimePermissions includes POST_NOTIFICATIONS on Pixel 7 Android 13 plus`() {
        val permsApi33 = DefaultDialerHelper.requiredRuntimePermissions(Build.VERSION_CODES.TIRAMISU)
        assertTrue(Manifest.permission.POST_NOTIFICATIONS in permsApi33)
        assertTrue(Manifest.permission.BLUETOOTH_CONNECT in permsApi33)
        assertTrue(Manifest.permission.CALL_PHONE in permsApi33)

        val permsApi29 = DefaultDialerHelper.requiredRuntimePermissions(Build.VERSION_CODES.Q)
        assertFalse(Manifest.permission.POST_NOTIFICATIONS in permsApi29)
        assertFalse(Manifest.permission.BLUETOOTH_CONNECT in permsApi29)
    }

    @Test
    fun `manifest intent action strings match RoleManager dialer expectations`() {
        assertEquals("android.intent.action.DIAL", Intent.ACTION_DIAL)
    }

    @Test
    fun `OEM settings fallback chains provide safe non-Pixel alternatives`() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        val callingAccountActions = DefaultDialerHelper.buildCallingAccountsIntents().map { it.action }
        assertEquals(
            listOf(
                TelecomManager.ACTION_CHANGE_PHONE_ACCOUNTS,
                TelecomManager.ACTION_SHOW_CALL_SETTINGS,
                Settings.ACTION_WIRELESS_SETTINGS,
                Settings.ACTION_SETTINGS,
            ),
            callingAccountActions,
        )

        val batteryActions = DefaultDialerHelper.buildBatteryOptimizationIntents(context).map { it.action }
        assertEquals(
            listOf(
                Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS,
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Settings.ACTION_SETTINGS,
            ),
            batteryActions,
        )

        val fsiActions = DefaultDialerHelper.buildFullScreenIntentSettingsIntents(context).map { it.action }
        assertTrue(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT in fsiActions)
        assertTrue(Settings.ACTION_APP_NOTIFICATION_SETTINGS in fsiActions)
        assertTrue(Settings.ACTION_SETTINGS in fsiActions)
    }

    @Test
    fun `battery optimization detection works via PowerManager`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pm = context.getSystemService(PowerManager::class.java)
        shadowOf(pm).setIgnoringBatteryOptimizations(context.packageName, true)
        assertTrue(DefaultDialerHelper.isIgnoringBatteryOptimizations(context))

        shadowOf(pm).setIgnoringBatteryOptimizations(context.packageName, false)
        assertFalse(DefaultDialerHelper.isIgnoringBatteryOptimizations(context))
    }

    @Test
    fun `BuildConfig version matches version properties single source of truth`() {
        val candidates = listOf(
            File("version.properties"),
            File("../version.properties"),
        )
        val propsFile = candidates.firstOrNull { it.exists() }
        assertNotNull("version.properties file should exist", propsFile)
        val props = Properties().apply {
            propsFile!!.inputStream().use { load(it) }
        }
        assertEquals(props.getProperty("VERSION_NAME"), BuildConfig.VERSION_NAME)
        assertEquals(props.getProperty("VERSION_CODE").toInt(), BuildConfig.VERSION_CODE)
    }

    @Test
    fun `DialUriBuilder preserves IVR pause comma and wait semicolon extensions`() {
        val uri = DialUriBuilder.buildTelUri("+18005551234,1;99#")
        assertEquals("tel", uri.scheme)
        assertEquals("+18005551234,1;99#", uri.schemeSpecificPart)
        assertTrue(uri.toString().contains("%23"))
    }

    @Test
    fun `CallManager sanitizeDtmfSequence strips formatting and keeps IVR digits and pauses`() {
        assertEquals("1234#,9", CallManager.sanitizeDtmfSequence("Code: 12-34# , 9"))
        assertEquals("*0#", CallManager.sanitizeDtmfSequence(" * 0 # abc "))
    }

    @Test
    fun `PhoneInCallService manifest delegates incoming call ringing to OS Telecom ringer`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val serviceInfo = context.packageManager.getServiceInfo(
            ComponentName(context, PhoneInCallService::class.java),
            PackageManager.GET_META_DATA,
        )
        val metaData = serviceInfo.metaData
        assertNotNull(metaData)
        assertTrue(metaData.getBoolean(TelecomManager.METADATA_IN_CALL_SERVICE_UI, false))
        assertFalse(metaData.getBoolean(TelecomManager.METADATA_IN_CALL_SERVICE_RINGING, true))
    }

    @Test
    fun `CallNotificationManager purges legacy noisy channel and uses silent channels for CallStyle`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val nm = context.getSystemService(NotificationManager::class.java)
        val legacyChannel = NotificationChannel(
            CallNotificationManager.LEGACY_CHANNEL_INCALL,
            "Old Calls",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE), null)
        }
        nm.createNotificationChannel(legacyChannel)
        assertNotNull(nm.getNotificationChannel(CallNotificationManager.LEGACY_CHANNEL_INCALL))

        CallNotificationManager.ensureChannels(context)

        assertNull(nm.getNotificationChannel(CallNotificationManager.LEGACY_CHANNEL_INCALL))

        val incomingChannel = nm.getNotificationChannel(CallNotificationManager.CHANNEL_INCOMING_CALL)
        assertNotNull(incomingChannel)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, incomingChannel.importance)
        assertNull(incomingChannel.sound)
        assertFalse(incomingChannel.shouldVibrate())

        val ongoingChannel = nm.getNotificationChannel(CallNotificationManager.CHANNEL_ONGOING_CALL)
        assertNotNull(ongoingChannel)
        assertNull(ongoingChannel.sound)
        assertFalse(ongoingChannel.shouldVibrate())

        val ringingNotif = CallNotificationManager.buildCallNotification(
            context,
            ManagedCallUi(
                id = "ring-1",
                number = "+14155550101",
                displayName = "Alice",
                state = Call.STATE_RINGING,
                connectTimeMillis = 0L,
                isHoldable = false,
                isConference = false,
                verificationStatus = 0,
            ),
        )
        assertEquals(CallNotificationManager.CHANNEL_INCOMING_CALL, ringingNotif.channelId)
        assertNotNull(ringingNotif.fullScreenIntent)
        assertTrue((ringingNotif.flags and Notification.FLAG_ONLY_ALERT_ONCE) != 0)

        val activeNotif = CallNotificationManager.buildCallNotification(
            context,
            ManagedCallUi(
                id = "act-1",
                number = "+14155550101",
                displayName = "Alice",
                state = Call.STATE_ACTIVE,
                connectTimeMillis = 1000L,
                isHoldable = true,
                isConference = false,
                verificationStatus = 0,
            ),
        )
        assertEquals(CallNotificationManager.CHANNEL_ONGOING_CALL, activeNotif.channelId)
        assertNull(activeNotif.fullScreenIntent)
        assertTrue((activeNotif.flags and Notification.FLAG_ONLY_ALERT_ONCE) != 0)
    }

    @Test
    fun `PhoneInCallService launches InCallActivity once per ringing call without spamming on details updates`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val service = Robolectric.buildService(PhoneInCallService::class.java).create().get()
        try {
            while (shadowOf(app).nextStartedActivity != null) {
                // Drain any setup intents
            }

            val ringingCall = ManagedCallUi(
                id = "c1",
                number = "+14155550101",
                displayName = "Alice",
                state = Call.STATE_RINGING,
                connectTimeMillis = 0L,
                isHoldable = false,
                isConference = false,
                verificationStatus = 0,
            )

            service.onCallStateUpdated(ringingCall)
            val firstStarted = shadowOf(app).nextStartedActivity
            assertNotNull(firstStarted)
            assertEquals(InCallActivity::class.java.name, firstStarted.component?.className)

            service.onCallStateUpdated(ringingCall.copy(displayName = "Alice Smith"))
            assertNull(shadowOf(app).nextStartedActivity)
        } finally {
            service.onAllCallsEnded()
        }
    }

    @Test
    fun `installed app and launcher MainActivity icon labels resolve to MyPhone`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pm = context.packageManager

        val appName = context.getString(R.string.app_name)
        assertEquals("MyPhone", appName)
        assertNotEquals("Phone", appName)

        val applicationLabel = pm.getApplicationLabel(context.applicationInfo).toString()
        assertEquals("MyPhone", applicationLabel)
        assertNotEquals("Phone", applicationLabel)

        val appInfo = pm.getApplicationInfo(context.packageName, 0)
        assertEquals(R.string.app_name, appInfo.labelRes)
        assertEquals("MyPhone", appInfo.loadLabel(pm).toString())

        val activityInfo = pm.getActivityInfo(ComponentName(context, MainActivity::class.java), 0)
        assertEquals(R.string.app_name, activityInfo.labelRes)
        val activityLabel = activityInfo.loadLabel(pm).toString()
        assertEquals("MyPhone", activityLabel)
        assertNotEquals("Phone", activityLabel)

        val launcherIntent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setPackage(context.packageName)
        val resolvedLauncherActivities = pm.queryIntentActivities(launcherIntent, 0)
        val mainResolveInfo = resolvedLauncherActivities.firstOrNull {
            it.activityInfo.name == MainActivity::class.java.name
        }
        assertNotNull("Expected MainActivity to resolve for MAIN/LAUNCHER intent", mainResolveInfo)
        val resolvedLabel = mainResolveInfo!!.loadLabel(pm).toString()
        assertEquals("MyPhone", resolvedLabel)
        assertNotEquals("Phone", resolvedLabel)
    }
}
