package com.myphone.dialer

import android.telecom.Connection
import android.telecom.TelecomManager
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.data.AppSettings
import com.myphone.dialer.domain.blocking.BlockDecision
import com.myphone.dialer.domain.telecom.WorkContactQuiet
import com.myphone.dialer.telecom.PhoneCallScreeningService
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/** Quiet hours for Work contacts: silent (with an SMS later) in the Work quiet hours, urgent repeat rings. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WorkContactQuietTest {

    private val zone: ZoneId = ZoneOffset.UTC
    private fun at(day: Int, hour: Int) = LocalDateTime.of(2026, 12, day, hour, 0).atZone(zone).toInstant().toEpochMilli()
    private val on = AppSettings(workContactsQuietEnabled = true) // default hours: 7 PM–9 AM and weekends

    private fun silence(
        settings: AppSettings = on,
        tags: Set<String> = setOf("Work"),
        vip: Boolean = false,
        emergency: Boolean = false,
        deliveryPass: Boolean = false,
        repeat: Boolean = false,
        now: Long = at(10, 21), // Thursday 9 PM
    ) = WorkContactQuiet.shouldSilence(settings, tags, vip, emergency, deliveryPass, repeat, now, zone)

    @Test
    fun `work contacts ring silently in the evening and at weekends, normally in work hours`() {
        assertTrue(silence())
        assertTrue(silence(now = at(11, 7))) // Friday 7 AM
        assertFalse(silence(now = at(10, 11))) // Thursday 11 AM
        assertTrue(silence(now = at(12, 11))) // Saturday 11 AM
        assertTrue(silence(tags = setOf("family", " work ")))
    }

    @Test
    fun `others, VIPs, emergencies, Delivery Pass and a second call within 5 minutes always ring`() {
        assertFalse(silence(settings = AppSettings()))
        assertFalse(silence(tags = setOf("Family")))
        assertFalse(silence(vip = true))
        assertFalse(silence(emergency = true))
        assertFalse(silence(deliveryPass = true))
        assertFalse(silence(repeat = true))
        assertEquals("Off work right now. I'll call you back tomorrow.", WorkContactQuiet.AUTO_REPLY_MESSAGE)
    }

    @Test
    fun `the screening service silences a Work contact in quiet hours`() {
        val app = ApplicationProvider.getApplicationContext<MyPhoneApplication>()
        val colleague = "+14155550311"
        val boss = "+14155550322"
        runBlocking {
            app.container.settingsRepository.setWorkContactsQuietEnabled(true)
            // Start == end: the whole day counts as quiet hours, so the test doesn't depend on the clock.
            app.container.settingsRepository.setWorkSimQuietSchedule(enabled = true, startMinute = 0, endMinute = 0, weekends = true)
        }
        app.container.contactsRepository.saveContact("Colleague", colleague)
        app.container.contactTagsRepository.addTag(colleague, "Work", "US")
        app.container.contactsRepository.saveContact("Boss", boss)
        app.container.contactTagsRepository.addTag(boss, "Work", "US")
        app.container.contactTagsRepository.addTag(boss, "VIP", "US")

        val service = Robolectric.buildService(PhoneCallScreeningService::class.java).create().get()
        val (decision, response) = service.screenCallValues(
            rawHandle = colleague,
            isIncoming = true,
            presentation = TelecomManager.PRESENTATION_ALLOWED,
            verificationStatus = Connection.VERIFICATION_STATUS_NOT_VERIFIED,
        )
        assertEquals(BlockDecision.Allowed, decision)
        assertTrue(response.silenceCall)

        val (_, bossResponse) = service.screenCallValues(
            rawHandle = boss,
            isIncoming = true,
            presentation = TelecomManager.PRESENTATION_ALLOWED,
            verificationStatus = Connection.VERIFICATION_STATUS_NOT_VERIFIED,
        )
        assertFalse(bossResponse.silenceCall)
    }
}
