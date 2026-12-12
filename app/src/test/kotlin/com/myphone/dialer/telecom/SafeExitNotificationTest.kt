package com.myphone.dialer.telecom

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.os.PowerManager
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSettings

/**
 * Safe Exit's fake call: when its screen can't open by itself (phone unlocked and in use, no
 * "display over other apps"), Android shows only a banner, so that banner must ring.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SafeExitNotificationTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val nm get() = context.getSystemService(NotificationManager::class.java)

    private fun posted(): Notification? = shadowOf(nm).allNotifications.firstOrNull {
        shadowOf(it).contentTitle?.toString() == "Office"
    }

    private fun screen(on: Boolean) {
        shadowOf(context.getSystemService(PowerManager::class.java)).setIsInteractive(on)
    }

    @Test
    fun phoneInUse_bannerRingsUntilTapped() {
        ShadowSettings.setCanDrawOverlays(false)
        screen(on = true)
        SafeExitCallScheduler.launchFakeIncomingCall(context, "Office", "Mobile")

        val n = posted()
        assertNotNull(n)
        checkNotNull(n)
        assertEquals(SafeExitCallScheduler.CHANNEL_ID_SAFE_EXIT_RINGING, n.channelId)
        assertTrue("rings until answered", n.flags and Notification.FLAG_INSISTENT != 0)
        val channel = nm.getNotificationChannel(SafeExitCallScheduler.CHANNEL_ID_SAFE_EXIT_RINGING)
        assertNotNull("ringing channel has a sound", channel.sound)
    }

    // Android 13: full-screen call screens need no extra permission (Robolectric can't grant the
    // Android 14 one, which phone apps get by default).
    @Test
    @Config(sdk = [33])
    fun screenOff_fullScreenCallRingsItself_notificationStaysQuiet() {
        ShadowSettings.setCanDrawOverlays(false)
        screen(on = false)
        SafeExitCallScheduler.launchFakeIncomingCall(context, "Office", "Mobile")

        val n = posted()!!
        assertEquals(SafeExitCallScheduler.CHANNEL_ID_SAFE_EXIT, n.channelId)
        assertEquals(0, n.flags and Notification.FLAG_INSISTENT)
        assertNull(nm.getNotificationChannel(SafeExitCallScheduler.CHANNEL_ID_SAFE_EXIT).sound)
    }

    @Test
    fun withDisplayOverApps_callScreenOpens_notificationStaysQuiet() {
        ShadowSettings.setCanDrawOverlays(true)
        screen(on = true)
        try {
            SafeExitCallScheduler.launchFakeIncomingCall(context, "Office", "Mobile")
            assertEquals(SafeExitCallScheduler.CHANNEL_ID_SAFE_EXIT, posted()!!.channelId)
        } finally {
            ShadowSettings.setCanDrawOverlays(false)
        }
    }
}
