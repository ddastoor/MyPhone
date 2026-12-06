package com.myphone.dialer.domain

import android.Manifest
import android.app.Application
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Build
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.telecom.Call
import android.telecom.Connection
import android.telecom.TelecomManager
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.MainActivity
import com.myphone.dialer.ProcessTextDialActivity
import com.myphone.dialer.R
import com.myphone.dialer.data.CallNote
import com.myphone.dialer.data.ContactPhone
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.domain.blocking.BlockDecision
import com.myphone.dialer.domain.blocking.BlockReason
import com.myphone.dialer.domain.blocking.BlockRule
import com.myphone.dialer.domain.blocking.BlockingSettings
import com.myphone.dialer.domain.blocking.CallBlockingEvaluator
import com.myphone.dialer.domain.blocking.IncomingCallContext
import com.myphone.dialer.domain.blocking.RuleKind
import com.myphone.dialer.domain.calendar.ConferenceBridgeParser
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.domain.export.CallDossierFormatter
import com.myphone.dialer.domain.export.CallLogCsvExporter
import com.myphone.dialer.domain.export.CallLogExportFilter
import com.myphone.dialer.domain.export.CsvDateRangeFilter
import com.myphone.dialer.domain.export.DocumentShareHelper
import com.myphone.dialer.domain.spam.SpamAssessment
import com.myphone.dialer.domain.spam.SpamCategory
import com.myphone.dialer.domain.spam.SpamVerdict
import com.myphone.dialer.domain.telecom.PaymentLaunchHelper
import com.myphone.dialer.domain.telecom.SmartDialClipParser
import com.myphone.dialer.domain.telecom.VideoCallIntegrationHelper
import com.myphone.dialer.domain.telecom.WorkspaceActionsHelper
import com.myphone.dialer.system.SpamShieldTileService
import com.myphone.dialer.telecom.CallbackReminderReceiver
import com.myphone.dialer.telecom.DefaultDialerHelper
import com.myphone.dialer.telecom.PhoneCallScreeningService
import com.myphone.dialer.telecom.PhoneInCallService
import com.myphone.dialer.ui.components.CallbackPresetCalculator
import com.myphone.dialer.widget.FollowUpWidgetProvider
import com.myphone.dialer.widget.SpeedDialWidgetProvider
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
import org.robolectric.shadows.ShadowContentResolver
import org.robolectric.shadows.ShadowToast
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WorkspaceIntegrationsDomainTest {

    private class FakeContactsDataProvider : ContentProvider() {
        var meetDataId: Long = 77L
        var meetMimeType: String = "vnd.android.cursor.item/com.google.android.apps.tachyon.phone"
        var returnRow: Boolean = true

        override fun onCreate(): Boolean = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor {
            val cols = projection ?: arrayOf(ContactsContract.Data._ID, ContactsContract.Data.MIMETYPE)
            val cursor = MatrixCursor(cols)
            if (returnRow && uri.toString().startsWith(ContactsContract.Data.CONTENT_URI.toString())) {
                cursor.addRow(
                    cols.map<String, Any?> { col ->
                        when (col) {
                            ContactsContract.Data._ID -> meetDataId
                            ContactsContract.Data.MIMETYPE -> meetMimeType
                            else -> null
                        }
                    }.toTypedArray()
                )
            }
            return cursor
        }

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    }

    private fun recordingContext(
        base: Context,
        launched: MutableList<Intent>,
        failPredicate: (Intent) -> Boolean = { false },
    ): Context = object : ContextWrapper(base) {
        override fun startActivity(intent: Intent) {
            launched += intent
            if (failPredicate(intent)) {
                throw ActivityNotFoundException("Blocked in test: ${intent.action}")
            }
        }
    }

    private fun registerResolvableActivity(context: Context, intent: Intent, pkg: String, cls: String = "$pkg.Activity") {
        val resolveInfo = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                packageName = pkg
                name = cls
            }
        }
        shadowOf(context.packageManager).addResolveInfoForIntent(intent, resolveInfo)
    }

    @Test
    fun `Global Privacy and Manifest Non-Regression enforces zero INTERNET and preserves all components`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pm = context.packageManager
        val pkgInfo = pm.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS or
                PackageManager.GET_ACTIVITIES or
                PackageManager.GET_SERVICES or
                PackageManager.GET_RECEIVERS or
                PackageManager.GET_PROVIDERS or
                PackageManager.GET_META_DATA,
        )

        val permissions = pkgInfo.requestedPermissions?.toSet().orEmpty()
        assertFalse(
            "App MUST NEVER declare android.permission.INTERNET",
            Manifest.permission.INTERNET in permissions,
        )
        assertTrue(Manifest.permission.READ_CALENDAR in permissions)
        assertTrue("com.android.alarm.permission.SET_ALARM" in permissions)

        // READ_CALENDAR must remain optional opt-in (never forced into startup permissions)
        assertFalse(Manifest.permission.READ_CALENDAR in DefaultDialerHelper.requiredRuntimePermissions(Build.VERSION_CODES.Q))
        assertFalse(
            Manifest.permission.READ_CALENDAR in DefaultDialerHelper.requiredRuntimePermissions(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
        )

        // App name preserved
        assertEquals("MyPhone", context.getString(R.string.app_name))

        // ROLE_DIALER intent filters preserved on MainActivity
        listOf(
            Intent(Intent.ACTION_DIAL),
            Intent(Intent.ACTION_DIAL, Uri.parse("tel:+14155550100")),
            Intent(Intent.ACTION_VIEW, Uri.parse("tel:+14155550100")).addCategory(Intent.CATEGORY_BROWSABLE),
            Intent(Intent.ACTION_CALL_BUTTON),
            Intent(Intent.ACTION_VIEW).setType("vnd.android.cursor.dir/calls"),
        ).forEach { dialIntent ->
            val resolved = pm.queryIntentActivities(dialIntent, 0)
            assertTrue(
                "MainActivity must resolve $dialIntent",
                resolved.any { it.activityInfo.name == MainActivity::class.java.name },
            )
        }

        // ROLE_CALL_SCREENING preserved
        val screeningInfo = pm.getServiceInfo(ComponentName(context, PhoneCallScreeningService::class.java), 0)
        assertTrue(screeningInfo.exported)
        assertEquals(Manifest.permission.BIND_SCREENING_SERVICE, screeningInfo.permission)

        // PhoneInCallService metadata preserved
        val inCallInfo = pm.getServiceInfo(
            ComponentName(context, PhoneInCallService::class.java),
            PackageManager.GET_META_DATA,
        )
        assertTrue(inCallInfo.metaData.getBoolean(TelecomManager.METADATA_IN_CALL_SERVICE_UI, false))
        assertFalse(inCallInfo.metaData.getBoolean(TelecomManager.METADATA_IN_CALL_SERVICE_RINGING, true))

        // CallbackReminderReceiver remains non-exported
        val reminderReceiverInfo = pm.getReceiverInfo(ComponentName(context, CallbackReminderReceiver::class.java), 0)
        assertFalse(reminderReceiverInfo.exported)

        // New components registered properly
        val providerInfo = pkgInfo.providers?.firstOrNull {
            it.name == "androidx.core.content.FileProvider"
        }
        assertNotNull("FileProvider must be registered", providerInfo)
        assertEquals("${context.packageName}.fileprovider", providerInfo!!.authority)
        assertFalse(providerInfo.exported)
        assertTrue(providerInfo.grantUriPermissions)

        val processTextInfo = pm.getActivityInfo(ComponentName(context, ProcessTextDialActivity::class.java), 0)
        assertTrue(processTextInfo.exported)
        assertEquals("Dial / Chat", processTextInfo.loadLabel(pm).toString())
        val processTextResolved = pm.queryIntentActivities(
            Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain"),
            0,
        )
        assertTrue(processTextResolved.any { it.activityInfo.name == ProcessTextDialActivity::class.java.name })

        val tileInfo = pm.getServiceInfo(ComponentName(context, SpamShieldTileService::class.java), 0)
        assertTrue(tileInfo.exported)
        assertEquals(Manifest.permission.BIND_QUICK_SETTINGS_TILE, tileInfo.permission)

        val speedDialWidgetInfo = pm.getReceiverInfo(ComponentName(context, SpeedDialWidgetProvider::class.java), 0)
        assertTrue(speedDialWidgetInfo.exported)

        val followUpWidgetInfo = pm.getReceiverInfo(ComponentName(context, FollowUpWidgetProvider::class.java), 0)
        assertTrue(followUpWidgetInfo.exported)
    }

    @Test
    fun `Item 1 ConferenceBridgeParser parses Meet, Zoom, Teams, Webex, generic bridges, and rejects non-bridges`() {
        val meet = ConferenceBridgeParser.parse(
            location = "https://meet.google.com/abc-defg-hij",
            description = "Or dial: (US) +1 650-555-0199 PIN: 123 456 789#",
        )
        assertNotNull(meet)
        assertEquals("+16505550199", meet!!.phoneNumber)
        assertEquals("123456789#", meet.pinCode)
        assertEquals("Google Meet", meet.providerLabel)
        assertEquals("+16505550199,123456789#", meet.dialableString)
        val meetUri = ConferenceBridgeParser.buildDialUri(meet)
        assertEquals("tel", meetUri.scheme)
        assertEquals("+16505550199,123456789#", meetUri.schemeSpecificPart)
        assertTrue(meetUri.toString().contains("%23"))

        val zoomOneTap = ConferenceBridgeParser.parse(
            location = "https://zoom.us/j/987654321",
            description = "One tap mobile\n+16505550199,,987654321#",
        )
        assertNotNull(zoomOneTap)
        assertEquals("Zoom", zoomOneTap!!.providerLabel)
        assertEquals("+16505550199,987654321#", zoomOneTap.dialableString)

        val zoomPasscode = ConferenceBridgeParser.parse(
            location = "https://zoom.us/j/abc",
            description = "Dial by your location\n+1 415 555 0123\nPasscode: 445566",
        )
        assertNotNull(zoomPasscode)
        assertEquals("+14155550123", zoomPasscode!!.phoneNumber)
        assertEquals("445566#", zoomPasscode.pinCode)
        assertEquals("+14155550123,445566#", zoomPasscode.dialableString)

        val teams = ConferenceBridgeParser.parse(
            location = "https://teams.microsoft.com/l/meetup-join/xyz",
            description = "Join by phone\n+1 425-555-0144\nPhone Conference ID: 456 789 123#",
        )
        assertNotNull(teams)
        assertEquals("Microsoft Teams", teams!!.providerLabel)
        assertEquals("+14255550144", teams.phoneNumber)
        assertEquals("456789123#", teams.pinCode)

        val webex = ConferenceBridgeParser.parse(
            location = "https://company.webex.com/meet/room",
            description = "Dial-in: +44 20 7946 0958\nAccess code: 77889900",
        )
        assertNotNull(webex)
        assertEquals("Webex", webex!!.providerLabel)
        assertEquals("+442079460958", webex.phoneNumber)
        assertEquals("77889900#", webex.pinCode)

        val generic = ConferenceBridgeParser.parse(
            location = null,
            description = "PIN: 5511\nDial-in: +91 80 4000 1234",
        )
        assertNotNull(generic)
        assertEquals("+918040001234", generic!!.phoneNumber)
        assertEquals("5511#", generic.pinCode)

        // Edge cases -> null
        assertNull(ConferenceBridgeParser.parse(null, null))
        assertNull(ConferenceBridgeParser.parse("", "   "))
        assertNull(ConferenceBridgeParser.parse("Coffee shop", "Call Alice at +1 415-555-0100 for lunch"))
        assertNull(ConferenceBridgeParser.parse("Zoom", "PIN: 123456#"))

        // Existing CallbackReminderDialog Calendar insert stays intact
        val calIntent = CallbackPresetCalculator.buildCalendarInsertIntent(
            phoneNumber = "+14155550100",
            displayName = "Alice",
            noteText = "Q4 review",
            remindAtMillis = 1_800_000_000_000L,
        )
        assertEquals(Intent.ACTION_INSERT, calIntent.action)
        assertEquals(CalendarContract.Events.CONTENT_URI, calIntent.data)
    }

    @Test
    fun `Item 2 VideoCallIntegrationHelper queries Tachyon MIME rows, builds Meet intents, and falls back gracefully`() {
        val baseContext = ApplicationProvider.getApplicationContext<Context>()
        val app = baseContext as Application
        val fakeProvider = FakeContactsDataProvider()
        val previousProvider = ShadowContentResolver.getProvider(ContactsContract.Data.CONTENT_URI)

        try {
            ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, fakeProvider)

            // Without READ_CONTACTS -> lookupMeetDataRow safely returns null and buildMeetVideoIntent uses ACTION_MEET_CALL
            shadowOf(app).denyPermissions(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE)
            assertNull(VideoCallIntegrationHelper.lookupMeetDataRow(baseContext, 42L))
            val fallbackIntent = VideoCallIntegrationHelper.buildMeetVideoIntent(baseContext, "+14155550100", 42L)
            assertNotNull(fallbackIntent)
            assertEquals(VideoCallIntegrationHelper.ACTION_MEET_CALL, fallbackIntent!!.action)
            assertEquals(VideoCallIntegrationHelper.GOOGLE_MEET_PACKAGE, fallbackIntent.`package`)
            assertEquals(Uri.parse("tel:+14155550100"), fallbackIntent.data)
            assertFalse(fallbackIntent.getBooleanExtra(VideoCallIntegrationHelper.EXTRA_MEET_IS_AUDIO_ONLY, true))

            assertNull(VideoCallIntegrationHelper.buildMeetVideoIntent(baseContext, "   ", null))

            // With READ_CONTACTS -> looks up Tachyon Data row
            shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS)
            val dataRow = VideoCallIntegrationHelper.lookupMeetDataRow(baseContext, 42L)
            assertNotNull(dataRow)
            assertEquals("content://com.android.contacts/data/77", dataRow!!.first.toString())
            assertEquals("vnd.android.cursor.item/com.google.android.apps.tachyon.phone", dataRow.second)

            val tachyonIntent = VideoCallIntegrationHelper.buildMeetVideoIntent(baseContext, "+14155550100", 42L)!!
            assertEquals(VideoCallIntegrationHelper.GOOGLE_MEET_PACKAGE, tachyonIntent.`package`)
            assertEquals("vnd.android.cursor.item/com.google.android.apps.tachyon.phone", tachyonIntent.type)

            // Launch when Google Meet IS resolvable
            registerResolvableActivity(baseContext, tachyonIntent, VideoCallIntegrationHelper.GOOGLE_MEET_PACKAGE)
            val launched = mutableListOf<Intent>()
            val recCtx = recordingContext(baseContext, launched)
            assertTrue(VideoCallIntegrationHelper.launchMeetVideoCall(recCtx, "+14155550100", 42L))
            assertEquals(VideoCallIntegrationHelper.GOOGLE_MEET_PACKAGE, launched.single().`package`)

            // When Google Meet is NOT resolvable, even if carrier ACTION_CALL / ACTION_DIAL IS available with CALL_PHONE,
            // VideoCallIntegrationHelper MUST NEVER fall back to a cellular call.
            fakeProvider.returnRow = false
            launched.clear()
            shadowOf(app).grantPermissions(Manifest.permission.CALL_PHONE)
            val carrierCallIntent = Intent(Intent.ACTION_CALL, Uri.parse("tel:+14155550200"))
            val carrierDialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:+14155550200"))
            registerResolvableActivity(baseContext, carrierCallIntent, "com.android.server.telecom")
            registerResolvableActivity(baseContext, carrierDialIntent, "com.android.dialer")
            val feedback = mutableListOf<String>()
            val noCarrierFallbackOk = VideoCallIntegrationHelper.launchMeetVideoCall(
                context = recCtx,
                rawNumber = "+14155550200",
                contactId = null,
                onFeedback = { feedback += it },
            )
            assertFalse(noCarrierFallbackOk)
            assertTrue("Must NEVER launch cellular fallback, got $launched", launched.isEmpty())
            assertEquals(VideoCallIntegrationHelper.VIDEO_UNAVAILABLE_MESSAGE, feedback.single())

            // When neither Meet nor WhatsApp is available -> safe feedback and returns false
            feedback.clear()
            val noHandlerOk = VideoCallIntegrationHelper.launchMeetVideoCall(
                context = recCtx,
                rawNumber = "+14155550999",
                contactId = null,
                onFeedback = { feedback += it },
            )
            assertFalse(noHandlerOk)
            assertTrue(launched.isEmpty())
            assertEquals(VideoCallIntegrationHelper.VIDEO_UNAVAILABLE_MESSAGE, feedback.single())
        } finally {
            ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, previousProvider)
            shadowOf(app).denyPermissions(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE)
        }
    }

    @Test
    fun `Item 3 WorkspaceActionsHelper Tasks and Keep intents target apps when installed and use chooser fallback safely`() {
        val baseContext = ApplicationProvider.getApplicationContext<Context>()
        val launched = mutableListOf<Intent>()
        val recCtx = recordingContext(baseContext, launched)

        val tasksIntent = WorkspaceActionsHelper.buildGoogleTasksIntent("Follow up with Alice", "Send contract")
        assertEquals(Intent.ACTION_SEND, tasksIntent.action)
        assertEquals("text/plain", tasksIntent.type)
        assertEquals(WorkspaceActionsHelper.GOOGLE_TASKS_PACKAGE, tasksIntent.`package`)
        assertEquals("Follow up with Alice", tasksIntent.getStringExtra(Intent.EXTRA_SUBJECT))
        assertTrue(tasksIntent.getStringExtra(Intent.EXTRA_TEXT)!!.contains("Send contract"))

        // Without Tasks installed -> falls back to ACTION_CHOOSER
        assertTrue(WorkspaceActionsHelper.launchGoogleTasks(recCtx, "Follow up with Alice", "Send contract"))
        assertEquals(Intent.ACTION_CHOOSER, launched.last().action)

        // With Tasks installed -> launches targeted package directly
        launched.clear()
        registerResolvableActivity(baseContext, tasksIntent, WorkspaceActionsHelper.GOOGLE_TASKS_PACKAGE)
        assertTrue(WorkspaceActionsHelper.launchGoogleTasks(recCtx, "Follow up with Alice", "Send contract"))
        assertEquals(WorkspaceActionsHelper.GOOGLE_TASKS_PACKAGE, launched.single().`package`)

        // Google Keep chooser fallback + ActivityNotFoundException safety
        launched.clear()
        assertTrue(WorkspaceActionsHelper.launchGoogleKeep(recCtx, "Call note: Bob", "Discussed pricing"))
        assertEquals(Intent.ACTION_CHOOSER, launched.last().action)

        val throwingCtx = recordingContext(baseContext, launched) { true }
        val feedback = mutableListOf<String>()
        assertFalse(WorkspaceActionsHelper.launchGoogleKeep(throwingCtx, "Call note", "Body") { feedback += it })
        assertEquals("Google Keep is not installed on this device", feedback.single())
    }

    @Test
    fun `Item 4 CallDossierFormatter and DocumentShareHelper Docs export format, escape, and share via FileProvider`() {
        val zone = ZoneId.of("UTC")
        val contact = PhoneContact(
            id = 10L,
            displayName = "Priya & <Sharma>",
            phones = listOf(
                ContactPhone("+919876543210", "Mobile"),
                ContactPhone("+918040001234", "Work"),
            ),
            email = "priya@example.com",
            notes = "VIP \"Enterprise\" client",
            postalAddress = "100 MG Road, Bengaluru",
        )
        val logs = listOf(
            CallLogEntry(
                id = 2L,
                number = "+919876543210",
                type = CallDirectionType.OUTGOING,
                timestampMillis = Instant.parse("2026-12-03T15:00:00Z").toEpochMilli(),
                durationSeconds = 125L,
                simLabel = "SIM 1",
                note = "Sent proposal",
            ),
            CallLogEntry(
                id = 1L,
                number = "+919876543210",
                type = CallDirectionType.MISSED,
                timestampMillis = Instant.parse("2026-12-03T09:00:00Z").toEpochMilli(),
                durationSeconds = 0L,
            ),
        )
        val notes = listOf(
            CallNote(
                id = 1L,
                phoneNumber = "+919876543210",
                noteText = "Follow up <script>alert(1)</script>",
                callTimestampMillis = Instant.parse("2026-12-03T15:00:00Z").toEpochMilli(),
                updatedAtMillis = Instant.parse("2026-12-03T15:05:00Z").toEpochMilli(),
            )
        )

        assertEquals("dossier-priya-sharma.md", CallDossierFormatter.suggestedMarkdownFileName(contact))
        assertEquals(
            "dossier-contact.md",
            CallDossierFormatter.suggestedMarkdownFileName(PhoneContact(1L, "   ", emptyList())),
        )

        val md = CallDossierFormatter.formatMarkdown(contact, logs, notes, zone)
        assertTrue(md.contains("# Contact Call Dossier: Priya & <Sharma>"))
        assertTrue(md.contains("**Mobile:** +919876543210"))
        assertTrue(md.contains("**Email:** priya@example.com"))
        assertTrue(md.contains("**Address:** 100 MG Road, Bengaluru"))
        assertTrue(md.contains("2m 5s"))
        // Chronological order: Missed (09:00) precedes Outgoing (15:00)
        assertTrue(md.indexOf("2026-12-03 09:00") < md.indexOf("2026-12-03 15:00"))
        assertTrue(md.contains("Follow up <script>alert(1)</script>"))

        val html = CallDossierFormatter.formatHtml(contact, logs, notes, zone)
        assertTrue(html.contains("Priya &amp; &lt;Sharma&gt;"))
        assertTrue(html.contains("VIP &quot;Enterprise&quot; client"))
        assertFalse(html.contains("<script>"))
        assertTrue(html.contains("&lt;script&gt;alert(1)&lt;/script&gt;"))

        // FileProvider URI generation & Docs launch/fallback + SAF file write
        val context = ApplicationProvider.getApplicationContext<Context>()
        val uri = DocumentShareHelper.writeExportFileAndGetUri(context, "dossier-test.md", md)
        assertNotNull(uri)
        assertEquals("${context.packageName}.fileprovider", uri!!.authority)
        assertTrue(uri.toString().contains("/exports/dossier-test.md"))

        val launched = mutableListOf<Intent>()
        val recCtx = recordingContext(context, launched)
        // Missing Docs -> chooser fallback
        assertTrue(DocumentShareHelper.launchOpenInDocs(recCtx, "dossier-test.md", md))
        assertEquals(Intent.ACTION_CHOOSER, launched.last().action)

        // Installed Docs -> targeted VIEW intent with real .docx MIME type and grant read permission
        launched.clear()
        val docxUri = DocumentShareHelper.writeBinaryExportFileAndGetUri(
            context,
            "dossier-test.docx",
            com.myphone.dialer.domain.export.DocxWriter.fromMarkdown("Contact Call Dossier", md),
        )!!
        val docsIntent = DocumentShareHelper.buildOpenInDocsIntent(
            docxUri,
            com.myphone.dialer.domain.export.DocxWriter.DOCX_MIME_TYPE,
            "Contact Call Dossier",
            DocumentShareHelper.GOOGLE_DOCS_PACKAGE,
        )
        registerResolvableActivity(context, docsIntent, DocumentShareHelper.GOOGLE_DOCS_PACKAGE)
        assertTrue(DocumentShareHelper.launchOpenInDocs(recCtx, "dossier-test.md", md))
        assertEquals(DocumentShareHelper.GOOGLE_DOCS_PACKAGE, launched.single().`package`)
        assertEquals(com.myphone.dialer.domain.export.DocxWriter.DOCX_MIME_TYPE, launched.single().type)
        assertTrue((launched.single().flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)

        // writeTextToUri writes file:// and fails cleanly on invalid URI
        val outFile = File(context.cacheDir, "saf_dossier_${System.nanoTime()}.md")
        try {
            assertTrue(DocumentShareHelper.writeTextToUri(context.contentResolver, Uri.fromFile(outFile), md).isSuccess)
            assertEquals(md, outFile.readText(Charsets.UTF_8))
            assertTrue(DocumentShareHelper.writeTextToUri(context.contentResolver, Uri.parse("content://invalid.authority/none"), md).isFailure)
        } finally {
            outFile.delete()
        }
    }

    @Test
    fun `Item 5 CallLogCsvExporter computes RFC-4180 CSV, BillableMinutes ceiling, filters, and Sheets launch`() {
        assertEquals(
            "Date,Time,Name,Number,Direction,DurationSeconds,BillableMinutes,SimSlot,SpamVerdict,CallNote",
            CallLogCsvExporter.CSV_HEADER,
        )
        assertEquals(0, CallLogCsvExporter.billableMinutesFor(CallDirectionType.INCOMING, 0L))
        assertEquals(1, CallLogCsvExporter.billableMinutesFor(CallDirectionType.INCOMING, 1L))
        assertEquals(1, CallLogCsvExporter.billableMinutesFor(CallDirectionType.OUTGOING, 60L))
        assertEquals(2, CallLogCsvExporter.billableMinutesFor(CallDirectionType.OUTGOING, 61L))
        assertEquals(3, CallLogCsvExporter.billableMinutesFor(CallDirectionType.INCOMING, 125L))
        assertEquals(0, CallLogCsvExporter.billableMinutesFor(CallDirectionType.MISSED, 90L))
        assertEquals(0, CallLogCsvExporter.billableMinutesFor(CallDirectionType.REJECTED, 90L))
        assertEquals(0, CallLogCsvExporter.billableMinutesFor(CallDirectionType.BLOCKED, 90L))
        assertEquals(0, CallLogCsvExporter.billableMinutesFor(CallDirectionType.VOICEMAIL, 90L))

        val zone = ZoneId.of("UTC")
        val now = Instant.parse("2026-12-04T12:00:00Z").toEpochMilli()
        val entries = listOf(
            CallLogEntry(
                id = 1L,
                number = "+14155550101",
                cachedName = "Doe, \"Jane\"",
                type = CallDirectionType.OUTGOING,
                timestampMillis = now - 2L * 24 * 3_600_000L, // 2 days ago
                durationSeconds = 65L,
                simLabel = "SIM 1",
                spamVerdict = SpamVerdict.NONE,
                note = "Line1\nLine2, \"quoted\"",
            ),
            CallLogEntry(
                id = 2L,
                number = "+14155550202",
                cachedName = "Bob",
                type = CallDirectionType.MISSED,
                timestampMillis = now - 12L * 24 * 3_600_000L, // 12 days ago
                durationSeconds = 45L,
                simLabel = "SIM 2",
                spamVerdict = SpamVerdict.SUSPECTED_SPAM,
            ),
            CallLogEntry(
                id = 3L,
                number = "+14155550303",
                cachedName = "Old Client",
                type = CallDirectionType.INCOMING,
                timestampMillis = now - 45L * 24 * 3_600_000L, // 45 days ago
                durationSeconds = 180L,
                simLabel = "SIM 1",
            ),
        )

        val csvAll = CallLogCsvExporter.exportCsv(entries, CallLogExportFilter(), now, zone)
        assertTrue(csvAll.startsWith(CallLogCsvExporter.CSV_HEADER + "\n"))
        assertTrue(csvAll.contains("\"Doe, \"\"Jane\"\"\""))
        assertTrue(csvAll.contains("\"Line1\nLine2, \"\"quoted\"\"\""))
        assertTrue(csvAll.contains(",OUTGOING,65,2,SIM 1,NONE,"))
        assertTrue(csvAll.contains(",MISSED,45,0,SIM 2,SUSPECTED_SPAM,"))

        assertEquals(1, CallLogCsvExporter.filterEntries(entries, CallLogExportFilter(CsvDateRangeFilter.LAST_7_DAYS), now).size)
        assertEquals(2, CallLogCsvExporter.filterEntries(entries, CallLogExportFilter(CsvDateRangeFilter.LAST_30_DAYS), now).size)
        assertEquals(1, CallLogCsvExporter.filterEntries(entries, CallLogExportFilter(direction = CallDirectionType.INCOMING), now).size)
        assertEquals(2, CallLogCsvExporter.filterEntries(entries, CallLogExportFilter(simSlot = "sim 1"), now).size)
        assertEquals(1, CallLogCsvExporter.filterEntries(entries, CallLogExportFilter(query = "quoted"), now).size)

        // Open in Google Sheets & chooser fallback
        val context = ApplicationProvider.getApplicationContext<Context>()
        val launched = mutableListOf<Intent>()
        val recCtx = recordingContext(context, launched)
        assertTrue(DocumentShareHelper.launchOpenInSheets(recCtx, "call_log_test.csv", csvAll))
        assertEquals(Intent.ACTION_CHOOSER, launched.last().action)

        launched.clear()
        val expectedUri = DocumentShareHelper.writeExportFileAndGetUri(context, "call_log_test.csv", csvAll)!!
        val sheetsIntent = DocumentShareHelper.buildOpenInSheetsIntent(expectedUri, "MyPhone Call Log", DocumentShareHelper.GOOGLE_SHEETS_PACKAGE)
        registerResolvableActivity(context, sheetsIntent, DocumentShareHelper.GOOGLE_SHEETS_PACKAGE)
        assertTrue(DocumentShareHelper.launchOpenInSheets(recCtx, "call_log_test.csv", csvAll))
        assertEquals(DocumentShareHelper.GOOGLE_SHEETS_PACKAGE, launched.single().`package`)
    }

    @Test
    fun `Items 6, 7, 8, 9, 10 parse text, build Maps geo, Follow-Up Email, Clock Timer, and Payment UPI intents safely`() {
        val baseContext = ApplicationProvider.getApplicationContext<Context>()

        // Item 6: SmartDialClipParser
        val parsedExt = SmartDialClipParser.parse("Call +1 (415) 555-0199 ext. 209")
        assertEquals("+14155550199;209", parsedExt?.dialableString)
        val parsedPin = SmartDialClipParser.parse("+91 80-4000-1234 PIN: 9911#")
        assertEquals("+918040001234,9911#", parsedPin?.dialableString)
        assertEquals("*#06#", SmartDialClipParser.parse("*#06#")?.dialableString)
        assertNull(SmartDialClipParser.parse("Meeting notes only"))

        // Item 7: Maps geo:
        val mapsUri = WorkspaceActionsHelper.buildMapsUri("1600 Amphitheatre Pkwy, CA")
        assertEquals("geo", mapsUri.scheme)
        assertTrue(mapsUri.toString().startsWith("geo:0,0?q="))
        assertFalse(WorkspaceActionsHelper.launchMapsNavigation(baseContext, "   "))

        val launched = mutableListOf<Intent>()
        val recCtx = recordingContext(baseContext, launched)
        assertTrue(WorkspaceActionsHelper.launchMapsNavigation(recCtx, "1600 Amphitheatre Pkwy, CA"))
        assertEquals(Intent.ACTION_VIEW, launched.single().action)
        assertEquals("geo", launched.single().data?.scheme)

        val throwingCtx = recordingContext(baseContext, launched) { true }
        val feedback = mutableListOf<String>()
        assertFalse(WorkspaceActionsHelper.launchMapsNavigation(throwingCtx, "1600 Amphitheatre Pkwy") { feedback += it })
        assertEquals("No Maps app available to navigate", feedback.single())

        // Item 8: Follow-Up Email mailto:
        assertNull(WorkspaceActionsHelper.buildFollowUpEmailIntent("   ", "Alice"))
        val fixedDate = LocalDate.of(2026, 12, 4)
        val mailIntent = WorkspaceActionsHelper.buildFollowUpEmailIntent(
            email = "alice@example.com",
            callerLabel = "Alice",
            latestNote = "Share Q4 budget",
            date = fixedDate,
        )
        assertNotNull(mailIntent)
        assertEquals(Intent.ACTION_SENDTO, mailIntent!!.action)
        assertEquals("mailto", mailIntent.data?.scheme)
        assertEquals("Follow-up from our call (2026-12-04)", mailIntent.getStringExtra(Intent.EXTRA_SUBJECT))
        assertTrue(mailIntent.getStringExtra(Intent.EXTRA_TEXT)!!.contains("Share Q4 budget"))
        assertFalse(WorkspaceActionsHelper.launchFollowUpEmail(throwingCtx, "alice@example.com", "Alice") { feedback.add(it) })

        // Item 9: Clock Timer AlarmClock.ACTION_SET_TIMER
        val timerIntent = WorkspaceActionsHelper.buildSetTimerIntent(15, "Priya")
        assertEquals(AlarmClock.ACTION_SET_TIMER, timerIntent.action)
        assertEquals(900, timerIntent.getIntExtra(AlarmClock.EXTRA_LENGTH, -1))
        assertEquals("Call timebox: Priya", timerIntent.getStringExtra(AlarmClock.EXTRA_MESSAGE))
        assertTrue(timerIntent.getBooleanExtra(AlarmClock.EXTRA_SKIP_UI, false))
        assertFalse(WorkspaceActionsHelper.launchCallTimer(throwingCtx, 15, "Priya") { feedback.add(it) })

        // Item 10: PaymentLaunchHelper
        assertEquals("9876543210", PaymentLaunchHelper.extractPayableNumber("+91 98765-43210", "IN"))
        assertEquals("9876543210", PaymentLaunchHelper.extractPayableNumber("09876543210", "IN"))
        assertEquals("4155550199", PaymentLaunchHelper.extractPayableNumber("+1 (415) 555-0199", "US"))
        assertEquals("", PaymentLaunchHelper.extractPayableNumber("   ", "US"))
        assertEquals("+919876543210", PaymentLaunchHelper.extractClipboardPhoneNumber("+91 98765-43210", "IN"))
        assertEquals("+919876543210", PaymentLaunchHelper.extractClipboardPhoneNumber("09876543210", "IN"))
        assertEquals("+14155550199", PaymentLaunchHelper.extractClipboardPhoneNumber("+1 (415) 555-0199", "US"))
        assertEquals("", PaymentLaunchHelper.extractClipboardPhoneNumber("   ", "US"))

        val clipboard = baseContext.getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newPlainText("clear", ""))

        launched.clear()
        feedback.clear()
        // Without UPI handler -> copies full E.164 number to clipboard, emits fallback message, returns false
        assertFalse(PaymentLaunchHelper.launchPayNumber(recCtx, "+91 98765-43210", "IN") { feedback += it })
        assertEquals("+919876543210", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
        assertEquals("Copied +919876543210 to clipboard (no UPI app installed)", feedback.single())
        assertTrue(launched.isEmpty())

        // With UPI handler registered -> copies full E.164 number & launches app normally via ACTION_MAIN
        registerResolvableActivity(baseContext, PaymentLaunchHelper.buildUpiIntent(), "com.example.upi")
        feedback.clear()
        assertTrue(PaymentLaunchHelper.launchPayNumber(recCtx, "+91 98765-43210", "IN") { feedback += it })
        assertEquals(Intent.ACTION_MAIN, launched.single().action)
        assertTrue(launched.single().data == null)
        assertTrue(feedback.single().contains("+919876543210"))
    }

    @Test
    fun `Item 11 CallBlockingEvaluator Strict Focus Shield blocks unknown non-contacts while allowing contacts, verified-safe, breakthrough, emergency, and outgoing`() {
        val shieldSettings = BlockingSettings(
            strictFocusShieldActive = true,
            allowContactsBypassPatterns = true,
            allowRepeatCallerBreakthrough = true,
        )
        val exactRule = BlockRule(
            id = 1L,
            rawPattern = "+14155550199",
            normalizedPattern = "+14155550199",
            kind = RuleKind.EXACT,
        )

        // Unknown non-contact -> Blocked
        val unknownDecision = CallBlockingEvaluator.evaluate(
            context = IncomingCallContext(rawHandle = "+14155550999", isSavedContact = false),
            rules = emptyList(),
            settings = shieldSettings,
        )
        assertEquals(BlockDecision.Blocked(BlockReason.UNKNOWN_OR_PRIVATE), unknownDecision)

        // Saved contact -> Allowed
        val contactDecision = CallBlockingEvaluator.evaluate(
            context = IncomingCallContext(rawHandle = "+14155550111", isSavedContact = true),
            rules = emptyList(),
            settings = shieldSettings,
        )
        assertEquals(BlockDecision.Allowed, contactDecision)

        // Exact block rule still blocks saved contact even with shield active
        val exactBlocked = CallBlockingEvaluator.evaluate(
            context = IncomingCallContext(rawHandle = "+14155550199", isSavedContact = true),
            rules = listOf(exactRule),
            settings = shieldSettings,
        )
        assertTrue(exactBlocked is BlockDecision.Blocked && exactBlocked.reason == BlockReason.EXACT_RULE)

        // VERIFIED_SAFE number -> Allowed
        val verifiedSafeDecision = CallBlockingEvaluator.evaluate(
            context = IncomingCallContext(
                rawHandle = "+14155550222",
                isSavedContact = false,
                spamAssessment = SpamAssessment(verdict = SpamVerdict.VERIFIED_SAFE, category = SpamCategory.NONE),
            ),
            rules = emptyList(),
            settings = shieldSettings,
        )
        assertEquals(BlockDecision.Allowed, verifiedSafeDecision)

        // Repeat caller breakthrough -> Allowed
        val repeatDecision = CallBlockingEvaluator.evaluate(
            context = IncomingCallContext(
                rawHandle = "+14155550333",
                isSavedContact = false,
                isRepeatCallerRecent = true,
            ),
            rules = emptyList(),
            settings = shieldSettings,
        )
        assertEquals(BlockDecision.Allowed, repeatDecision)

        // Emergency number -> Allowed
        assertEquals(
            BlockDecision.Allowed,
            CallBlockingEvaluator.evaluate(
                context = IncomingCallContext(rawHandle = "911", isSavedContact = false),
                rules = emptyList(),
                settings = shieldSettings,
            ),
        )

        // Outgoing call -> Allowed
        assertEquals(
            BlockDecision.Allowed,
            CallBlockingEvaluator.evaluate(
                context = IncomingCallContext(rawHandle = "+14155550999", isIncoming = false),
                rules = emptyList(),
                settings = shieldSettings,
            ),
        )

        // Shield off -> non-contact normal caller allowed
        assertEquals(
            BlockDecision.Allowed,
            CallBlockingEvaluator.evaluate(
                context = IncomingCallContext(rawHandle = "+14155550999", isSavedContact = false),
                rules = emptyList(),
                settings = shieldSettings.copy(strictFocusShieldActive = false),
            ),
        )
    }
}
