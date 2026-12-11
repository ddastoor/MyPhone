package com.myphone.dialer

import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.domain.calllog.CallLogGrouper
import com.myphone.dialer.ui.MainViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Regression tests for UI flakiness fixes (row identity, due-reminder replay). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UiStabilityRegressionTest {

    private val zone = ZoneId.of("UTC")
    private val noon = LocalDateTime.of(2026, 12, 11, 12, 0).atZone(zone).toInstant().toEpochMilli()

    private fun entry(id: Long, number: String, type: CallDirectionType, time: Long) =
        CallLogEntry(id = id, number = number, type = type, timestampMillis = time)

    @Test
    fun `Recents row keeps its identity when MyPhone's row is replaced by Android's after a call`() {
        val older = entry(1, "+919800000001", CallDirectionType.INCOMING, noon - 3_600_000L)
        val localRow = entry(-77, "+919822233344", CallDirectionType.OUTGOING, noon - 1_000L)
        val osRow = entry(5_432, "+919822233344", CallDirectionType.OUTGOING, noon - 4_000L)
        val today = LocalDate.of(2026, 12, 11)

        val before = CallLogGrouper.group(listOf(localRow, older), today = today, zoneId = zone)
        val after = CallLogGrouper.group(listOf(osRow, older), today = today, zoneId = zone)

        assertEquals(before.map { it.key }, after.map { it.key })
        assertEquals("keys are unique", after.size, after.map { it.key }.toSet().size)
    }

    @Test
    fun `repeated calls to one number in a day still get unique row keys`() {
        val a = entry(1, "+919800000001", CallDirectionType.OUTGOING, noon - 1_000L)
        val b = entry(2, "+919800000002", CallDirectionType.OUTGOING, noon - 2_000L)
        val c = entry(3, "+919800000001", CallDirectionType.OUTGOING, noon - 3_000L)
        val groups = CallLogGrouper.group(listOf(a, b, c), today = LocalDate.of(2026, 12, 11), zoneId = zone)
        assertEquals(3, groups.map { it.key }.toSet().size)
    }

    @Test
    fun `a due reminder is shown only while that occurrence is still pending`() {
        val app = ApplicationProvider.getApplicationContext<MyPhoneApplication>()
        val repo = app.container.callbackRemindersRepository
        val reminder = repo.scheduleReminder(
            phoneNumber = "+919820417392",
            displayName = "Khushnaz",
            remindAtMillis = System.currentTimeMillis() + 60_000L,
            defaultCountryIso = "IN",
        )!!
        val vm = MainViewModel(app)
        assertTrue(vm.isStillDue(reminder))

        val snoozed = repo.snoozeReminder(reminder.id, snoozeMinutes = 15)!!
        assertFalse("The old occurrence was snoozed", vm.isStillDue(reminder))
        assertTrue(vm.isStillDue(snoozed))

        repo.deleteReminder(reminder.id)
        assertFalse(vm.isStillDue(snoozed))
    }
}
