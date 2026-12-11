package com.myphone.dialer

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.data.CallbackReminder
import com.myphone.dialer.telecom.CallNotificationManager
import com.myphone.dialer.telecom.EmergencyCallGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Regression tests for the full-codebase bug-hunt sweep (v1.33.0).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BugHuntRegressionTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test
    fun `emergency guard opens a two hour callback window after an outgoing emergency call`() {
        val start = 1_800_000_000_000L
        assertFalse(EmergencyCallGuard.isWithinCallbackWindow(context, start))

        EmergencyCallGuard.recordOutgoingEmergencyCall(context, start)

        assertTrue(EmergencyCallGuard.isWithinCallbackWindow(context, start + 60L * 60L * 1000L))
        assertTrue(
            "A private-number PSAP callback must bypass MyPhone blocking",
            EmergencyCallGuard.shouldBypassBlocking(context, null, null, start + 5L * 60L * 1000L),
        )
        assertFalse(
            EmergencyCallGuard.isWithinCallbackWindow(
                context,
                start + EmergencyCallGuard.CALLBACK_WINDOW_MILLIS + 1L,
            ),
        )
    }

    @Test
    fun `emergency numbers always bypass blocking even without a recent outgoing emergency call`() {
        assertTrue(EmergencyCallGuard.shouldBypassBlocking(context, null, "112", nowMillis = 0L))
        assertFalse(EmergencyCallGuard.shouldBypassBlocking(context, null, "+919876543210", nowMillis = 0L))
    }

    @Test
    fun `callback reminder stays private on the lock screen and Call Now requires unlocking`() {
        val reminder = CallbackReminder(
            id = 9L,
            phoneKey = "+919876543210",
            phoneNumber = "+919876543210",
            displayName = "Dr. Rao",
            noteText = "Discuss biopsy result",
            remindAtMillis = System.currentTimeMillis() + 60_000L,
            createdAtMillis = System.currentTimeMillis(),
            updatedAtMillis = System.currentTimeMillis(),
        )
        val notification = CallNotificationManager.buildCallbackReminderNotification(context, reminder)

        assertEquals(android.app.Notification.VISIBILITY_PRIVATE, notification.visibility)
        val publicVersion = notification.publicVersion
        assertNotNull("A redacted lock-screen version must be provided", publicVersion)
        val publicText = publicVersion!!.extras.getCharSequence("android.title").toString() + " " +
            publicVersion.extras.getCharSequence("android.text").toString()
        assertFalse(publicText.contains("Rao"))
        assertFalse(publicText.contains("biopsy"))

        val callNow = notification.actions.first { it.title.toString() == "Call Now" }
        assertTrue("Call Now must not dial from a locked phone", callNow.isAuthenticationRequired)

        val channel = context.getSystemService(android.app.NotificationManager::class.java)
            .getNotificationChannel(CallNotificationManager.CHANNEL_REMINDERS)
        assertNotNull(channel)
        assertTrue(channel.lockscreenVisibility != android.app.Notification.VISIBILITY_PUBLIC)
    }
}
