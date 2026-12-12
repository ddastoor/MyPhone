package com.myphone.dialer

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.os.Bundle
import android.telecom.TelecomManager
import android.telephony.SmsManager
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.data.CalendarEventSnapshot
import com.myphone.dialer.domain.calendar.OutOfOfficeDetector
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.system.QuietUntilAlarm
import com.myphone.dialer.telecom.MissedCallActionReceiver
import com.myphone.dialer.telecom.MissedCallNotificationReceiver
import com.myphone.dialer.telecom.MissedCallNotifier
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
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/** Integrations batch 4: missed-call notification with reply, out-of-office reply, quiet until alarm. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class IntegrationsBatch4Test {

    private val app: MyPhoneApplication
        get() = ApplicationProvider.getApplicationContext()

    private val now = System.currentTimeMillis()
    private fun missed(id: Long, number: String, name: String?, minutesAgo: Long) =
        CallLogEntry(id = id, number = number, cachedName = name, type = CallDirectionType.MISSED, timestampMillis = now - minutesAgo * 60_000L)

    // --- Missed-call notification ----------------------------------------------------------------

    @Test
    fun `the notification names the caller, or counts several`() {
        val one = MissedCallNotifier.summarize(1, "+919820011223", listOf(missed(1, "+919820011223", "Aarav", 2)), now)!!
        assertEquals("Missed call from Aarav", one.title)
        assertEquals("+91 98200 11223", one.text)

        val log = listOf(missed(1, "+919820011223", "Aarav", 2), missed(2, "+919811144556", "Diya", 10), missed(3, "+911408889999", null, 30))
        val three = MissedCallNotifier.summarize(3, null, log, now)!!
        assertEquals("3 missed calls", three.title)
        assertEquals("Latest: Aarav, Diya, +91 140 888 9999", three.text)

        val fallback = MissedCallNotifier.summarize(1, "+919867712345", emptyList(), now)!!
        assertEquals("call log not readable yet: the reported number", "Missed call from +91 98677 12345", fallback.title)
        assertNull(MissedCallNotifier.summarize(0, null, log, now))
    }

    @Test
    fun `one missed call offers call back, an inline reply and a reminder`() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.SEND_SMS)
        MissedCallNotifier.show(app, MissedCallNotifier.summarize(1, null, listOf(missed(1, "+919820011223", "Aarav", 2)), now)!!)
        val nm = app.getSystemService(NotificationManager::class.java)
        val posted = shadowOf(nm).getNotification(MissedCallNotifier.NOTIFICATION_ID)
        assertNotNull(posted)
        assertEquals("Missed call from Aarav", posted.extras.getCharSequence(NotificationCompat.EXTRA_TITLE).toString())
        assertEquals(listOf("Call back", "Message", "Remind in 1h"), posted.actions.map { it.title.toString() })
        assertNotNull("Message has an inline reply", posted.actions[1].remoteInputs?.firstOrNull())
        assertEquals(Notification_VISIBILITY_PRIVATE, posted.visibility)

        MissedCallNotifier.clear(app)
        assertNull(shadowOf(nm).getNotification(MissedCallNotifier.NOTIFICATION_ID))
    }

    @Test
    fun `without SMS permission, Message opens the messages app instead of an inline reply`() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        shadowOf(app).denyPermissions(Manifest.permission.SEND_SMS)
        MissedCallNotifier.show(app, MissedCallNotifier.summarize(1, null, listOf(missed(1, "+919820011223", "Aarav", 2)), now)!!)
        val nm = app.getSystemService(NotificationManager::class.java)
        val message = shadowOf(nm).getNotification(MissedCallNotifier.NOTIFICATION_ID).actions[1]
        assertEquals("Message", message.title.toString())
        assertNull(message.remoteInputs?.firstOrNull())
        val opened = shadowOf(message.actionIntent).savedIntent
        assertEquals(Intent.ACTION_SENDTO, opened.action)
        assertTrue(opened.data.toString().endsWith("9820011223"))
    }

    @Test
    fun `a reply that can't be sent stays one tap away instead of being lost`() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        shadowOf(app).denyPermissions(Manifest.permission.SEND_SMS)
        val intent = Intent(app, MissedCallActionReceiver::class.java).apply {
            action = MissedCallNotifier.ACTION_REPLY
            putExtra(MissedCallNotifier.EXTRA_NUMBER, "+919820011223")
            putExtra(MissedCallNotifier.EXTRA_NAME, "Aarav")
        }
        RemoteInput.addResultsToIntent(
            arrayOf(RemoteInput.Builder(MissedCallNotifier.KEY_REPLY_TEXT).build()),
            intent,
            Bundle().apply { putCharSequence(MissedCallNotifier.KEY_REPLY_TEXT, "Call you at 5") },
        )
        MissedCallActionReceiver().onReceive(app, intent)
        val nm = app.getSystemService(NotificationManager::class.java)
        val failed = shadowOf(nm).getNotification(MissedCallNotifier.REPLY_FAILED_NOTIFICATION_ID)
        assertNotNull(failed)
        assertEquals("Couldn't send your reply to Aarav", failed.extras.getCharSequence(NotificationCompat.EXTRA_TITLE).toString())
        assertTrue(shadowOf(failed.contentIntent).savedIntent.getStringExtra("sms_body").orEmpty().contains("Call you at 5"))
    }

    @Test
    fun `typing a reply in the notification sends it as SMS`() {
        shadowOf(app).grantPermissions(Manifest.permission.SEND_SMS)
        val intent = Intent(app, MissedCallActionReceiver::class.java).apply {
            action = MissedCallNotifier.ACTION_REPLY
            putExtra(MissedCallNotifier.EXTRA_NUMBER, "+919820011223")
        }
        RemoteInput.addResultsToIntent(
            arrayOf(RemoteInput.Builder(MissedCallNotifier.KEY_REPLY_TEXT).build()),
            intent,
            Bundle().apply { putCharSequence(MissedCallNotifier.KEY_REPLY_TEXT, "In a meeting, will call at 5") },
        )
        MissedCallActionReceiver().onReceive(app, intent)
        val sms = shadowOf(app.getSystemService(SmsManager::class.java)).lastSentTextMessageParams
        assertEquals("In a meeting, will call at 5", sms.text)
        assertTrue(sms.destinationAddress.endsWith("9820011223"))
    }

    @Test
    fun `remind in 1h sets a call-back reminder`() {
        MissedCallActionReceiver().onReceive(
            app,
            Intent(app, MissedCallActionReceiver::class.java).apply {
                action = MissedCallNotifier.ACTION_REMIND
                putExtra(MissedCallNotifier.EXTRA_NUMBER, "+919811144556")
                putExtra(MissedCallNotifier.EXTRA_NAME, "Diya")
            },
        )
        val reminder = app.container.callbackRemindersRepository.getActiveRemindersSnapshot()
            .single { it.phoneNumber.endsWith("9811144556") }
        assertTrue(reminder.remindAtMillis - System.currentTimeMillis() in 59 * 60_000L..61 * 60_000L)
    }

    @Test
    fun `zero missed calls from Android clears the notification`() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        MissedCallNotifier.show(app, MissedCallNotifier.summarize(1, "+919820011223", emptyList(), now)!!)
        MissedCallNotificationReceiver().onReceive(
            app,
            Intent(TelecomManager.ACTION_SHOW_MISSED_CALLS_NOTIFICATION).putExtra(TelecomManager.EXTRA_NOTIFICATION_COUNT, 0),
        )
        assertNull(shadowOf(app.getSystemService(NotificationManager::class.java)).getNotification(MissedCallNotifier.NOTIFICATION_ID))
    }

    // --- Out of office --------------------------------------------------------------------------

    private fun utcMidnight(date: LocalDate) = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

    @Test
    fun `an all-day vacation on the calendar means away until its last day`() {
        val zone = ZoneId.of("Asia/Kolkata")
        val today = LocalDate.of(2026, 12, 11)
        val at = LocalDateTime.of(2026, 12, 11, 15, 0).atZone(zone).toInstant().toEpochMilli()
        val vacation = CalendarEventSnapshot(1, "Vacation - Goa", utcMidnight(today.minusDays(1)), utcMidnight(today.plusDays(4)), isAllDay = true)
        val away = OutOfOfficeDetector.findActiveAway(listOf(vacation), at, zone)!!
        assertEquals(LocalDate.of(2026, 12, 14), away.lastDay)
        assertEquals("I'm away until Mon 14 Dec and will get back to you when I'm back.", OutOfOfficeDetector.replyMessage(away, today))
        val oneDay = CalendarEventSnapshot(2, "OOO", utcMidnight(today), utcMidnight(today.plusDays(1)), isAllDay = true)
        assertEquals("I'm away today and will get back to you tomorrow.", OutOfOfficeDetector.replyMessage(OutOfOfficeDetector.findActiveAway(listOf(oneDay), at, zone)!!, today))
    }

    @Test
    fun `short or unrelated events are not out of office`() {
        val zone = ZoneId.of("Asia/Kolkata")
        val at = LocalDateTime.of(2026, 12, 11, 15, 0).atZone(zone).toInstant().toEpochMilli()
        val shortLeave = CalendarEventSnapshot(1, "Leave early", at - 30 * 60_000L, at + 60 * 60_000L)
        assertNull("under 4 hours", OutOfOfficeDetector.findActiveAway(listOf(shortLeave), at, zone))
        assertFalse(OutOfOfficeDetector.looksAway("Leaves review with Priya"))
        assertFalse(OutOfOfficeDetector.looksAway("Board meeting"))
        assertTrue(OutOfOfficeDetector.looksAway("Annual leave"))
        assertTrue(OutOfOfficeDetector.looksAway("Out of office: conference"))
    }

    // --- Quiet until alarm ----------------------------------------------------------------------

    @Test
    fun `quiet lasts until 7 tomorrow without an alarm, and turns on Strict Focus Shield`() {
        val zone = ZoneId.of("Asia/Kolkata")
        val late = LocalDateTime.of(2026, 12, 11, 23, 0).atZone(zone).toInstant().toEpochMilli()
        assertEquals(LocalDateTime.of(2026, 12, 12, 7, 0).atZone(zone).toInstant().toEpochMilli(), QuietUntilAlarm.fallbackWakeMillis(late, zone))
        val early = LocalDateTime.of(2026, 12, 11, 5, 0).atZone(zone).toInstant().toEpochMilli()
        assertEquals(LocalDateTime.of(2026, 12, 11, 7, 0).atZone(zone).toInstant().toEpochMilli(), QuietUntilAlarm.fallbackWakeMillis(early, zone))

        val until = QuietUntilAlarm.start(app)
        val settings = app.container.settingsRepository.readSnapshotBlocking()
        assertTrue(settings.isStrictFocusShieldActive())
        assertTrue(kotlin.math.abs(settings.strictFocusShieldUntilMillis - until) < 5_000L)
        QuietUntilAlarm.stop(app)
        assertFalse(app.container.settingsRepository.readSnapshotBlocking().isStrictFocusShieldActive())
    }

    private companion object {
        const val Notification_VISIBILITY_PRIVATE = android.app.Notification.VISIBILITY_PRIVATE
    }
}
