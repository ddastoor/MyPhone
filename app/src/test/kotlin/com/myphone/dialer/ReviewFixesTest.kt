package com.myphone.dialer

import android.app.job.JobScheduler
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Looper
import android.telecom.Connection
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.data.BlockedNumbersRepository
import com.myphone.dialer.data.CalendarEventSnapshot
import com.myphone.dialer.data.ContactPhotoWriter
import com.myphone.dialer.data.PhotoNotesStore
import com.myphone.dialer.data.SettingsRepository
import com.myphone.dialer.data.SpamReputationRepository
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.calendar.ExpectedCallMatcher
import com.myphone.dialer.domain.calendar.OutOfOfficeDetector
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.system.AutoBackup
import com.myphone.dialer.telecom.MusicResumer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.Duration
import java.time.ZoneOffset
import javax.crypto.KeyGenerator

/** Fixes from the code review of the overnight features. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReviewFixesTest {

    private val app: MyPhoneApplication get() = ApplicationProvider.getApplicationContext()
    private val now = 1_800_000_000_000L

    private fun event(
        title: String,
        ownCalendar: Boolean = true,
        organizer: Boolean = true,
        guests: List<String> = emptyList(),
        allDay: Boolean = true,
    ) = CalendarEventSnapshot(
        eventId = 1,
        title = title,
        beginMillis = now - 3_600_000L,
        endMillis = now + 20 * 3_600_000L,
        attendeeEmails = guests,
        isAllDay = allDay,
        isOwnCalendar = ownCalendar,
        isOrganizer = organizer,
    )

    @Test
    fun `out-of-office only follows your own away events`() {
        assertNotNull(OutOfOfficeDetector.findActiveAway(listOf(event("Vacation")), now, ZoneOffset.UTC))
        // "Holidays in UK" calendar, a partner's shared calendar.
        assertNull(OutOfOfficeDetector.findActiveAway(listOf(event("Summer bank holiday", ownCalendar = false)), now, ZoneOffset.UTC))
        // A colleague's "annual leave" invitation on your calendar.
        assertNull(
            OutOfOfficeDetector.findActiveAway(
                listOf(event("Priya – annual leave", organizer = false, guests = listOf("priya@example.com"))),
                now,
                ZoneOffset.UTC,
            ),
        )
    }

    @Test
    fun `expected calls only count events on your own calendars`() {
        val mine = event("Plumber 98200 11223", allDay = false)
        assertNotNull(ExpectedCallMatcher.findEvent("+919820011223", listOf(mine), now))
        assertNull(ExpectedCallMatcher.findEvent("+919820011223", listOf(mine.copy(isOwnCalendar = false)), now))
    }

    @Test
    fun `a spoofed caller ID keeps its warning even when the number is in your calendar`() {
        val dbName = "review_${System.nanoTime()}.db"
        val db = AppDatabaseHelper(app, dbName = dbName)
        val ds = File(app.filesDir, "review_${System.nanoTime()}.preferences_pb")
        try {
            val settings = SettingsRepository(app, PreferenceDataStoreFactory.create { ds })
            val repo = BlockedNumbersRepository(app, db, settings, SpamReputationRepository(db, settings), expectedCallLookup = { true })
            val (_, assessment) = repo.evaluateIncomingWithSpam(
                rawNumber = "+919820011223",
                verificationStatus = Connection.VERIFICATION_STATUS_FAILED,
                defaultCountryIso = "IN",
            )
            assertTrue(assessment.isSpam)
        } finally {
            db.close()
            app.deleteDatabase(dbName)
            ds.delete()
        }
    }

    @Test
    fun `the weekly backup job comes back after a force-stop`() {
        AutoBackup.Secrets.keyOverride = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        AutoBackup.turnOn(app, Uri.parse("content://com.android.externalstorage.documents/tree/primary%3ADocuments"), "correct horse")
        val scheduler = app.getSystemService(JobScheduler::class.java)
        scheduler.cancelAll() // what a force-stop does
        assertNull(scheduler.getPendingJob(AutoBackup.JOB_ID))
        AutoBackup.ensureScheduled(app)
        assertNotNull(scheduler.getPendingJob(AutoBackup.JOB_ID))

        AutoBackup.turnOff(app)
        AutoBackup.ensureScheduled(app)
        assertNull(scheduler.getPendingJob(AutoBackup.JOB_ID))
    }

    @Test
    fun `the contact photo goes on the Google entry, never a messaging app's copy`() {
        assertEquals(2L, ContactPhotoWriter.pickRawContact(listOf(1L to "com.whatsapp", 2L to "com.google", 3L to null)))
        assertEquals(3L, ContactPhotoWriter.pickRawContact(listOf(1L to "com.whatsapp", 3L to null)))
        assertNull(ContactPhotoWriter.pickRawContact(listOf(1L to "com.whatsapp", 4L to "org.telegram.messenger")))
    }

    @Test
    fun `Use as only accepts pictures from other apps, not MyPhone's own files`() {
        assertTrue(ContactPhotoWriter.isAcceptableSource(app, Uri.parse("content://media/external/images/media/42")))
        assertFalse(ContactPhotoWriter.isAcceptableSource(app, Uri.fromFile(File(app.filesDir, "secret.jpg"))))
        assertFalse(ContactPhotoWriter.isAcceptableSource(app, Uri.parse("content://${app.packageName}.fileprovider/photo_notes/x.jpg")))

        val activity = Robolectric.buildActivity(
            SetContactPhotoActivity::class.java,
            Intent(Intent.ACTION_ATTACH_DATA).setDataAndType(Uri.fromFile(File(app.filesDir, "secret.jpg")), "image/jpeg"),
        ).create().get()
        Thread.sleep(300)
        shadowOf(Looper.getMainLooper()).idle()
        assertNull(shadowOf(activity).nextStartedActivity)
    }

    @Test
    fun `a call arriving before the music resumes doesn't lose the resume`() {
        val audio = shadowOf(app.getSystemService(AudioManager::class.java))
        audio.setIsMusicActive(true)
        MusicResumer.onCallAdded(app, callCount = 1)
        audio.setIsMusicActive(false)
        MusicResumer.onAllCallsEnded(app, enabled = true)
        // A second call rings within the 1.5 s: no Play into its ringing...
        MusicResumer.onCallAdded(app, callCount = 1)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3))
        assertEquals(0, MusicResumer.resumesSent)
        // ...but the music still resumes once that call ends.
        MusicResumer.onAllCallsEnded(app, enabled = true)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3))
        assertEquals(1, MusicResumer.resumesSent)
    }

    @Test
    fun `deleting a call from Recents deletes its photos`() {
        val number = "+919820011223"
        val at = 1_765_000_000_000L
        val photo = PhotoNotesStore.newPhotoFile(app, number, at).apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val other = PhotoNotesStore.newPhotoFile(app, number, at + 60_000L).apply { writeBytes(byteArrayOf(1)) }
        app.container.callLogRepository.deleteEntry(
            CallLogEntry(id = 7, number = number, cachedName = null, type = CallDirectionType.OUTGOING, timestampMillis = at),
        )
        assertFalse(photo.exists())
        assertTrue(other.exists())

        app.container.callLogRepository.clearAll()
        assertFalse(other.exists())
    }
}
