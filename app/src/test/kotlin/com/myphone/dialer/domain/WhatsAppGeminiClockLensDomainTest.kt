package com.myphone.dialer.domain

import android.Manifest
import android.app.Application
import android.app.role.RoleManager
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
import android.os.Looper
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.MediaStore
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.MainActivity
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.ShareImportActivity
import com.myphone.dialer.data.ContactPhone
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.domain.export.DocumentShareHelper
import com.myphone.dialer.domain.export.VCardCodec
import com.myphone.dialer.domain.spam.SpamCategory
import com.myphone.dialer.domain.telecom.BusinessCardOcrParser
import com.myphone.dialer.domain.telecom.CountryTimeZoneResolver
import com.myphone.dialer.domain.telecom.DirectChatHelper
import com.myphone.dialer.domain.telecom.DirectChatPlatform
import com.myphone.dialer.domain.telecom.GeminiPromptHelper
import com.myphone.dialer.domain.telecom.GoogleLensHelper
import com.myphone.dialer.domain.telecom.WhatsAppIntegrationHelper
import com.myphone.dialer.domain.telecom.WorkspaceActionsHelper
import com.myphone.dialer.telecom.PhoneCallScreeningService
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
import org.robolectric.shadows.ShadowContentResolver
import org.robolectric.shadows.ShadowToast
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WhatsAppGeminiClockLensDomainTest {

    private class FakeContactsDataProvider : ContentProvider() {
        val rows = mutableListOf<Pair<Long, String>>()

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
            if (uri.toString().startsWith(ContactsContract.Data.CONTENT_URI.toString())) {
                rows.forEach { (id, mime) ->
                    cursor.addRow(
                        cols.map<String, Any?> { col ->
                            when (col) {
                                ContactsContract.Data._ID -> id
                                ContactsContract.Data.MIMETYPE -> mime
                                else -> null
                            }
                        }.toTypedArray()
                    )
                }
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
                throw ActivityNotFoundException("Blocked in test: ${intent.action} ${intent.`package`}")
            }
        }
    }

    private fun registerResolvableActivity(
        context: Context,
        intent: Intent,
        pkg: String,
        cls: String = "$pkg.Activity",
    ) {
        val resolveInfo = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                packageName = pkg
                name = cls
            }
        }
        shadowOf(context.packageManager).addResolveInfoForIntent(intent, resolveInfo)
    }

    @Test
    fun `Global Privacy and Manifest Contracts enforce zero INTERNET, preserve ROLE_DIALER and ROLE_CALL_SCREENING, and expose ShareImportActivity`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pm = context.packageManager
        val pkgInfo = pm.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS or
                PackageManager.GET_ACTIVITIES or
                PackageManager.GET_SERVICES or
                PackageManager.GET_PROVIDERS or
                PackageManager.GET_META_DATA,
        )

        val permissions = pkgInfo.requestedPermissions?.toSet().orEmpty()
        assertFalse("App must NEVER declare INTERNET", Manifest.permission.INTERNET in permissions)
        assertTrue(Manifest.permission.READ_CALENDAR in permissions)
        assertTrue("com.android.alarm.permission.SET_ALARM" in permissions)

        // ROLE_DIALER filters intact on MainActivity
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

        // ROLE_CALL_SCREENING intact
        val screeningInfo = pm.getServiceInfo(ComponentName(context, PhoneCallScreeningService::class.java), 0)
        assertTrue(screeningInfo.exported)
        assertEquals(Manifest.permission.BIND_SCREENING_SERVICE, screeningInfo.permission)

        // FileProvider intact
        val provider = pkgInfo.providers?.firstOrNull { it.name == "androidx.core.content.FileProvider" }
        assertNotNull(provider)
        assertEquals("${context.packageName}.fileprovider", provider!!.authority)
        assertFalse(provider.exported)
        assertTrue(provider.grantUriPermissions)

        // ShareImportActivity registered & exported for SEND + VIEW
        val shareInfo = pm.getActivityInfo(ComponentName(context, ShareImportActivity::class.java), 0)
        assertTrue(shareInfo.exported)
        assertTrue((shareInfo.flags and ActivityInfo.FLAG_EXCLUDE_FROM_RECENTS) != 0)
        assertTrue((shareInfo.flags and ActivityInfo.FLAG_NO_HISTORY) != 0)
        assertEquals("Import Contact", shareInfo.loadLabel(pm).toString())

        listOf(
            Intent(Intent.ACTION_SEND).setType("text/plain"),
            Intent(Intent.ACTION_SEND).setType("text/x-vcard"),
            Intent(Intent.ACTION_SEND).setType("text/vcard"),
            Intent(Intent.ACTION_VIEW).setType("text/x-vcard").addCategory(Intent.CATEGORY_BROWSABLE),
            Intent(Intent.ACTION_VIEW).setType("text/vcard").addCategory(Intent.CATEGORY_BROWSABLE),
        ).forEach { importIntent ->
            val resolved = pm.queryIntentActivities(importIntent, 0)
            assertTrue(
                "ShareImportActivity must resolve $importIntent",
                resolved.any { it.activityInfo.name == ShareImportActivity::class.java.name },
            )
        }
    }

    @Test
    fun `Suite 1 DirectChatHelper builds encoded WhatsApp message URIs, targets WhatsApp and W4B, and falls back safely to SMS`() {
        val baseContext = ApplicationProvider.getApplicationContext<Context>()

        // URI builder checks
        assertEquals(
            "whatsapp://send?phone=14155550100&text=Can't%20talk%20now.",
            DirectChatHelper.buildWhatsAppMessageUri("+1 (415) 555-0100", "Can't talk now.", "US"),
        )
        assertEquals(
            "whatsapp://send?phone=919876543210",
            DirectChatHelper.buildWhatsAppMessageUri("09876543210", "   ", "IN"),
        )
        assertEquals("", DirectChatHelper.buildWhatsAppMessageUri("   ", "Hello", "US"))
        assertNull(DirectChatHelper.buildWhatsAppMessageIntent("   ", "Hello", "US"))

        val smsWithBody = DirectChatHelper.buildSmsWithBodyIntent("9876543210", "Call back please", "IN")!!
        assertEquals(Intent.ACTION_SENDTO, smsWithBody.action)
        assertEquals("smsto:+919876543210", smsWithBody.data.toString())
        assertEquals("Call back please", smsWithBody.getStringExtra("sms_body"))

        // Blank number returns false safely
        val feedback = mutableListOf<String>()
        val launched = mutableListOf<Intent>()
        val recCtx = recordingContext(baseContext, launched)
        assertFalse(DirectChatHelper.launchWhatsAppWithMessage(recCtx, "   ", "Hi") { feedback += it })
        assertTrue(feedback.single().contains("valid phone number"))
        assertTrue(launched.isEmpty())

        // WhatsApp Business (com.whatsapp.w4b) resolvable when consumer WhatsApp absent
        val w4bTarget = DirectChatHelper.buildWhatsAppMessageIntent(
            rawNumber = "+14155550100",
            message = "In a meeting",
            defaultCountryIso = "US",
            packageName = DirectChatHelper.WHATSAPP_BUSINESS_PACKAGE,
        )!!
        registerResolvableActivity(baseContext, w4bTarget, DirectChatHelper.WHATSAPP_BUSINESS_PACKAGE)
        assertTrue(DirectChatHelper.launchWhatsAppWithMessage(recCtx, "+14155550100", "In a meeting", "US"))
        assertEquals(DirectChatHelper.WHATSAPP_BUSINESS_PACKAGE, launched.single().`package`)
        assertEquals("whatsapp://send?phone=14155550100&text=In%20a%20meeting", launched.single().data.toString())

        // Consumer WhatsApp (com.whatsapp) takes priority when resolvable
        launched.clear()
        val waTarget = DirectChatHelper.buildWhatsAppMessageIntent(
            rawNumber = "+14155550100",
            message = "In a meeting",
            defaultCountryIso = "US",
            packageName = DirectChatHelper.WHATSAPP_PACKAGE,
        )!!
        registerResolvableActivity(baseContext, waTarget, DirectChatHelper.WHATSAPP_PACKAGE)
        assertTrue(DirectChatHelper.launchWhatsAppWithMessage(recCtx, "+14155550100", "In a meeting", "US"))
        assertEquals(DirectChatHelper.WHATSAPP_PACKAGE, launched.single().`package`)

        // Neither WhatsApp package registered -> tries generic whatsapp://, falls back to SMS with sms_body
        launched.clear()
        feedback.clear()
        val smsFallbackCtx = recordingContext(baseContext, launched) { intent ->
            intent.data?.scheme == "whatsapp"
        }
        assertTrue(
            DirectChatHelper.launchWhatsAppWithMessage(
                context = smsFallbackCtx,
                rawNumber = "+919876543210",
                message = "Running late",
                defaultCountryIso = "IN",
                onFeedback = { feedback += it },
            )
        )
        assertEquals("smsto", launched.last().data?.scheme)
        assertEquals("Running late", launched.last().getStringExtra("sms_body"))
        assertEquals("WhatsApp is not installed; opened SMS instead", feedback.single())

        // When both WhatsApp and SMS fail -> returns false cleanly without throwing
        launched.clear()
        feedback.clear()
        val failAllCtx = recordingContext(baseContext, launched) { true }
        assertFalse(
            DirectChatHelper.launchWhatsAppWithMessage(
                context = failAllCtx,
                rawNumber = "+919876543210",
                message = "Running late",
                defaultCountryIso = "IN",
                onFeedback = { feedback += it },
            )
        )
        assertEquals("WhatsApp is not installed on this device", feedback.single())

        // launchDirectChat with initialMessage pre-populates SMS sms_body
        launched.clear()
        assertTrue(
            DirectChatHelper.launchDirectChat(
                context = recCtx,
                rawNumber = "+14155550199",
                platform = DirectChatPlatform.SMS,
                defaultCountryIso = "US",
                initialMessage = "Address: 100 Main St",
            )
        )
        assertEquals("smsto:+14155550199", launched.single().data.toString())
        assertEquals("Address: 100 Main St", launched.single().getStringExtra("sms_body"))
    }

    @Test
    fun `Suite 1 WhatsAppIntegrationHelper inspects ContactsContract VoIP and Video MIME rows with READ_CONTACTS guard and safe fallbacks`() {
        val baseContext = ApplicationProvider.getApplicationContext<Context>()
        val app = baseContext as Application
        val fakeProvider = FakeContactsDataProvider()
        val previousProvider = ShadowContentResolver.getProvider(ContactsContract.Data.CONTENT_URI)

        try {
            ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, fakeProvider)
            fakeProvider.rows += 101L to WhatsAppIntegrationHelper.MIME_WHATSAPP_VOIP_CALL
            fakeProvider.rows += 202L to WhatsAppIntegrationHelper.MIME_WHATSAPP_VIDEO_CALL

            // Without READ_CONTACTS -> returns null and builds whatsapp:// fallback
            shadowOf(app).denyPermissions(Manifest.permission.READ_CONTACTS)
            assertNull(WhatsAppIntegrationHelper.lookupWhatsAppDataRow(baseContext, 42L, preferVideo = false))
            assertNull(WhatsAppIntegrationHelper.lookupWhatsAppDataRow(baseContext, null, preferVideo = false))
            assertNull(WhatsAppIntegrationHelper.lookupWhatsAppDataRow(baseContext, -1L, preferVideo = false))

            val chatFallbackIntent = WhatsAppIntegrationHelper.buildWhatsAppCallIntent(
                context = baseContext,
                rawNumber = "+14155550123",
                contactId = 42L,
                defaultCountryIso = "US",
            )
            assertNotNull(chatFallbackIntent)
            assertEquals("whatsapp://send?phone=14155550123", chatFallbackIntent!!.data.toString())

            // With READ_CONTACTS -> selects VoIP or Video row according to preferVideo
            shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS)
            val voipRow = WhatsAppIntegrationHelper.lookupWhatsAppDataRow(baseContext, 42L, preferVideo = false)
            assertNotNull(voipRow)
            assertEquals("content://com.android.contacts/data/101", voipRow!!.first.toString())
            assertEquals(WhatsAppIntegrationHelper.MIME_WHATSAPP_VOIP_CALL, voipRow.second)

            val videoRow = WhatsAppIntegrationHelper.lookupWhatsAppDataRow(baseContext, 42L, preferVideo = true)
            assertNotNull(videoRow)
            assertEquals("content://com.android.contacts/data/202", videoRow!!.first.toString())
            assertEquals(WhatsAppIntegrationHelper.MIME_WHATSAPP_VIDEO_CALL, videoRow.second)

            // Resolvable WhatsApp Business VoIP call launches W4B with Data URI & MIME type
            val w4bVoipIntent = WhatsAppIntegrationHelper.buildWhatsAppCallIntent(
                context = baseContext,
                rawNumber = "+14155550123",
                contactId = 42L,
                preferVideo = false,
                packageName = WhatsAppIntegrationHelper.WHATSAPP_BUSINESS_PACKAGE,
            )!!
            registerResolvableActivity(baseContext, w4bVoipIntent, WhatsAppIntegrationHelper.WHATSAPP_BUSINESS_PACKAGE)

            val launched = mutableListOf<Intent>()
            val recCtx = recordingContext(baseContext, launched)
            assertTrue(WhatsAppIntegrationHelper.launchWhatsAppCall(recCtx, "+14155550123", contactId = 42L))
            assertEquals(WhatsAppIntegrationHelper.WHATSAPP_BUSINESS_PACKAGE, launched.single().`package`)
            assertEquals(WhatsAppIntegrationHelper.MIME_WHATSAPP_VOIP_CALL, launched.single().type)

            // When all WhatsApp launchers throw -> polite Toast/feedback & returns false
            fakeProvider.rows.clear()
            val feedback = mutableListOf<String>()
            val failCtx = recordingContext(baseContext, launched) { true }
            assertFalse(
                WhatsAppIntegrationHelper.launchWhatsAppCall(
                    context = failCtx,
                    rawNumber = "+14155550123",
                    contactId = null,
                    onFeedback = { feedback += it },
                )
            )
            assertEquals("WhatsApp is not installed on this device", feedback.single())
        } finally {
            ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, previousProvider)
            shadowOf(app).denyPermissions(Manifest.permission.READ_CONTACTS)
        }
    }

    @Test
    fun `Suite 1 VCardCodec round-trips RFC 2426 vCard 3_0 and DocumentShareHelper shares vcf via FileProvider`() {
        val contact = PhoneContact(
            id = 55L,
            displayName = "Priya, Sharma; PhD",
            phones = listOf(
                ContactPhone("+919876543210", "Mobile"),
                ContactPhone("+918040001234", "Work"),
            ),
            email = "priya@acme.com",
            notes = "Key client\\nVIP; Line 2",
            postalAddress = "100 MG Road, Bengaluru",
        )

        assertEquals("priya-sharma-phd.vcf", VCardCodec.suggestedVcfFileName(contact))
        assertEquals("contact.vcf", VCardCodec.suggestedVcfFileName(PhoneContact(1L, "   ", emptyList())))

        val vcf = VCardCodec.exportVCard(contact)
        assertTrue(vcf.contains("BEGIN:VCARD\r\n"))
        assertTrue(vcf.contains("VERSION:3.0\r\n"))
        assertTrue(vcf.contains("FN:Priya\\, Sharma\\; PhD"))
        assertTrue(vcf.contains("TEL;TYPE=MOBILE:+919876543210"))
        assertTrue(vcf.contains("TEL;TYPE=WORK:+918040001234"))
        assertTrue(vcf.contains("EMAIL;TYPE=INTERNET:priya@acme.com"))
        assertTrue(vcf.contains("ADR;TYPE=HOME:;;100 MG Road\\, Bengaluru;;;;"))
        assertTrue(vcf.contains("END:VCARD"))

        val parsed = VCardCodec.parseVCards(vcf)
        assertEquals(1, parsed.size)
        val first = parsed.single()
        assertEquals("Priya, Sharma; PhD", first.displayName)
        assertEquals(2, first.phones.size)
        assertEquals("+919876543210", first.phones[0].number)
        assertEquals("Mobile", first.phones[0].label)
        assertEquals("+918040001234", first.phones[1].number)
        assertEquals("Work", first.phones[1].label)
        assertEquals("priya@acme.com", first.email)
        assertEquals("100 MG Road, Bengaluru", first.postalAddress)
        assertTrue(first.notes.contains("Key client"))

        // Line unfolding + N fallback + multiple vCards + malformed/null inputs
        val multiFolded = """
            BEGIN:VCARD
            VERSION:3.0
            N:Doe;Jane;M;;
            FN:Jane
             M. Doe
            TEL;TYPE=HOME,VOICE:+14155550101
            END:VCARD
            BEGIN:VCARD
            VERSION:3.0
            N:Smith;Bob;;;
            TEL;TYPE=FAX:+14155550202
            END:VCARD
        """.trimIndent()
        val multiParsed = VCardCodec.parseVCards(multiFolded)
        assertEquals(2, multiParsed.size)
        assertEquals("JaneM. Doe", multiParsed[0].displayName)
        assertEquals("Home", multiParsed[0].phones.single().label)
        assertEquals("Bob Smith", multiParsed[1].displayName)
        assertEquals("Fax", multiParsed[1].phones.single().label)

        assertTrue(VCardCodec.parseVCards(null).isEmpty())
        assertTrue(VCardCodec.parseVCards("   ").isEmpty())
        assertTrue(VCardCodec.parseVCards("not a vcard").isEmpty())

        // DocumentShareHelper.launchShareVCard FileProvider & chooser/targeted dispatch
        val context = ApplicationProvider.getApplicationContext<Context>()
        val launched = mutableListOf<Intent>()
        val recCtx = recordingContext(context, launched)

        assertTrue(DocumentShareHelper.launchShareVCard(recCtx, contact))
        val chooser = launched.single()
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        @Suppress("DEPRECATION")
        val wrapped = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals(Intent.ACTION_SEND, wrapped.action)
        assertEquals("text/x-vcard", wrapped.type)
        assertTrue((wrapped.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
        @Suppress("DEPRECATION")
        val streamUri = wrapped.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
        assertEquals("${context.packageName}.fileprovider", streamUri.authority)
        assertTrue(streamUri.toString().endsWith("/exports/priya-sharma-phd.vcf"))

        // Targeted WhatsApp share when resolvable
        launched.clear()
        val targeted = Intent(Intent.ACTION_SEND).apply {
            type = "text/x-vcard"
            setPackage(DirectChatHelper.WHATSAPP_PACKAGE)
        }
        registerResolvableActivity(context, targeted, DirectChatHelper.WHATSAPP_PACKAGE)
        assertTrue(DocumentShareHelper.launchShareVCard(recCtx, contact, targetPackage = DirectChatHelper.WHATSAPP_PACKAGE))
        assertEquals(DirectChatHelper.WHATSAPP_PACKAGE, launched.single().`package`)
    }

    @Test
    fun `Suite 2 GeminiPromptHelper builds structured prompts, strips PII from scam prompts, copies clipboard, and falls back safely`() {
        val followUp = GeminiPromptHelper.buildFollowUpDraftPrompt(
            contactName = "Priya Sharma",
            phoneNumber = "+919876543210",
            callNotes = listOf("Send revised quote", "Confirm Friday timeline"),
            dossierSummary = "Previous call 5m",
            voicemailTranscript = "Please email the final PDF",
        )
        assertTrue(followUp.contains("Priya Sharma"))
        assertTrue(followUp.contains("Send revised quote"))
        assertTrue(followUp.contains("Confirm Friday timeline"))
        assertTrue(followUp.contains("Please email the final PDF"))
        assertTrue(followUp.contains("Previous call 5m"))

        val emptyFollowUp = GeminiPromptHelper.buildFollowUpDraftPrompt(null, "+14155550101")
        assertTrue(emptyFollowUp.contains("+14155550101"))

        val prep = GeminiPromptHelper.buildPreCallPrepPrompt(
            contactName = "Aarav",
            phoneNumber = "+919811112222",
            pinnedNotes = listOf("Ask about Q4 SLA"),
            lastCallSummary = "Outgoing (2:10)",
            upcomingMeetingTitle = "Q4 Architecture Review",
        )
        assertTrue(prep.contains("Aarav"))
        assertTrue(prep.contains("Q4 Architecture Review"))
        assertTrue(prep.contains("Outgoing (2:10)"))
        assertTrue(prep.contains("Ask about Q4 SLA"))

        // Sanitized scam-check prompt masks subscriber digits and omits personal identifiers
        val scamPrompt = GeminiPromptHelper.buildSanitizedScamCheckPrompt(
            rawNumber = "+14155550199",
            defaultCountryIso = "US",
            spamCategory = SpamCategory.TELEMARKETER,
            spamReasons = listOf("High-frequency spoofed caller"),
            voicemailTranscript = "Your bank account is suspended, press 1 immediately",
        )
        assertFalse("Raw subscriber number must NOT appear in sanitized prompt", scamPrompt.contains("4155550199"))
        assertFalse("Last 6 subscriber digits must be masked", scamPrompt.contains("550199"))
        assertTrue(scamPrompt.contains("+14155XXXXXX"))
        assertTrue(scamPrompt.contains("United States"))
        assertTrue(scamPrompt.contains(SpamCategory.TELEMARKETER.displayName))
        assertTrue(scamPrompt.contains("High-frequency spoofed caller"))
        assertTrue(scamPrompt.contains("Your bank account is suspended"))

        val shortScam = GeminiPromptHelper.buildSanitizedScamCheckPrompt("1234")
        assertTrue(shortScam.contains("XXXX"))
        assertFalse(shortScam.contains("1234"))

        // Launcher tests: clipboard + Gemini package -> ACTION_ASSIST -> chooser -> unavailable
        val baseContext = ApplicationProvider.getApplicationContext<Context>()
        val clipboard = baseContext.getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newPlainText("clear", ""))

        val launched = mutableListOf<Intent>()
        val recCtx = recordingContext(baseContext, launched)
        val feedback = mutableListOf<String>()

        // 1. Neither Gemini nor Assist resolvable -> chooser fallback + clipboard populated
        assertTrue(GeminiPromptHelper.launchGeminiPrompt(recCtx, followUp, onFeedback = { feedback += it }))
        assertEquals(followUp, clipboard.primaryClip?.getItemAt(0)?.text?.toString())
        assertEquals(Intent.ACTION_CHOOSER, launched.single().action)

        // 2. ACTION_ASSIST resolvable -> launches ASSIST with feedback
        launched.clear()
        feedback.clear()
        registerResolvableActivity(baseContext, Intent(Intent.ACTION_ASSIST), "com.example.assist")
        assertTrue(GeminiPromptHelper.launchGeminiPrompt(recCtx, prep, onFeedback = { feedback += it }))
        assertEquals(Intent.ACTION_ASSIST, launched.single().action)
        assertEquals(prep, launched.single().getStringExtra(Intent.EXTRA_TEXT))
        assertEquals("Copied prompt and opened assistant", feedback.single())

        // 3. Gemini package resolvable -> targets com.google.android.apps.bard directly
        launched.clear()
        val geminiIntent = GeminiPromptHelper.buildGeminiIntent(scamPrompt)
        assertEquals(GeminiPromptHelper.GEMINI_PACKAGE, geminiIntent.`package`)
        registerResolvableActivity(baseContext, geminiIntent, GeminiPromptHelper.GEMINI_PACKAGE)
        assertTrue(GeminiPromptHelper.launchGeminiPrompt(recCtx, scamPrompt))
        assertEquals(GeminiPromptHelper.GEMINI_PACKAGE, launched.single().`package`)
        assertEquals(Intent.ACTION_SEND, launched.single().action)
        assertEquals(scamPrompt, launched.single().getStringExtra(Intent.EXTRA_TEXT))

        // 4. All activities throw ActivityNotFoundException -> returns false & reports clipboard feedback
        feedback.clear()
        val failCtx = recordingContext(baseContext, launched) { true }
        assertFalse(GeminiPromptHelper.launchGeminiPrompt(failCtx, scamPrompt, onFeedback = { feedback += it }))
        assertEquals("Prompt copied to clipboard; Gemini app is not installed", feedback.single())
    }

    @Test
    fun `Suite 3 WorkspaceActionsHelper Clock Alarm and CountryTimeZoneResolver handle 40+ prefixes, off-hours, and DST-safe 9 AM conversions`() {
        val baseContext = ApplicationProvider.getApplicationContext<Context>()

        // Alarm intent construction & clamping
        val alarmIntent = WorkspaceActionsHelper.buildClockAlarmIntent(
            hour = 29,
            minute = -5,
            message = "Call Tokyo Office",
            vibrate = true,
            skipUi = false,
        )
        assertEquals(AlarmClock.ACTION_SET_ALARM, alarmIntent.action)
        assertEquals(23, alarmIntent.getIntExtra(AlarmClock.EXTRA_HOUR, -1))
        assertEquals(0, alarmIntent.getIntExtra(AlarmClock.EXTRA_MINUTES, -1))
        assertEquals("Call Tokyo Office", alarmIntent.getStringExtra(AlarmClock.EXTRA_MESSAGE))
        assertTrue(alarmIntent.getBooleanExtra(AlarmClock.EXTRA_VIBRATE, false))
        assertFalse(alarmIntent.getBooleanExtra(AlarmClock.EXTRA_SKIP_UI, true))

        val launched = mutableListOf<Intent>()
        val feedback = mutableListOf<String>()
        val recCtx = recordingContext(baseContext, launched)
        assertTrue(WorkspaceActionsHelper.launchClockAlarm(recCtx, 7, 5, "Call London", onFeedback = { feedback += it }))
        assertEquals(AlarmClock.ACTION_SET_ALARM, launched.single().action)
        assertEquals("Alarm prepared for 07:05", feedback.single())

        feedback.clear()
        val failCtx = recordingContext(baseContext, launched) { true }
        assertFalse(WorkspaceActionsHelper.launchClockAlarm(failCtx, 7, 5, "Call London", onFeedback = { feedback += it }))
        assertEquals("No Clock app available to set alarm", feedback.single())

        // CountryTimeZoneResolver prefix coverage >= 40
        val supported = CountryTimeZoneResolver.allSupportedCountries()
        assertTrue("Expected >= 40 prefixes, got ${supported.size}", supported.size >= 40)
        listOf(
            "+14155550100" to "US",
            "+442079460958" to "GB",
            "+33142685500" to "FR",
            "+493025550100" to "DE",
            "+97145550100" to "AE",
            "+6565550100" to "SG",
            "+81312345678" to "JP",
            "+6125550100" to "AU",
            "+919876543210" to "IN",
            "+97714000000" to "NP",
        ).forEach { (number, expectedIso) ->
            assertEquals(expectedIso, CountryTimeZoneResolver.resolveCountryForNumber(number)?.countryIso)
        }
        assertNull(CountryTimeZoneResolver.resolveCountryForNumber("4155550100"))
        assertNull(CountryTimeZoneResolver.resolveCountryForNumber("+12"))

        // Foreign checks (US/CA share +1)
        assertFalse(CountryTimeZoneResolver.isForeignNumber("+14155550100", "US"))
        assertFalse(CountryTimeZoneResolver.isForeignNumber("+14165550100", "CA"))
        assertTrue(CountryTimeZoneResolver.isForeignNumber("+442079460958", "US"))

        // Domestic number never triggers guard
        val tokyoLate = Instant.parse("2026-12-04T14:30:00Z").toEpochMilli()
        assertNull(CountryTimeZoneResolver.evaluateForNumber("+14155550100", "US", tokyoLate, ZoneId.of("America/New_York")))

        // Tokyo at 23:30 JST (off-hours) -> next 09:00 JST = 00:00Z = 19:00 EST & 05:30 IST
        val tokyoGuardEst = CountryTimeZoneResolver.evaluateForNumber(
            rawNumber = "+81312345678",
            defaultCountryIso = "US",
            nowMillis = tokyoLate,
            userZoneId = ZoneId.of("America/New_York"),
        )!!
        assertTrue(tokyoGuardEst.isForeignZone)
        assertTrue(tokyoGuardEst.isOffHours)
        assertEquals(23, tokyoGuardEst.destinationHour)
        assertEquals(19, tokyoGuardEst.nextNineAmLocalHour)
        assertEquals(0, tokyoGuardEst.nextNineAmLocalMinute)

        val tokyoGuardIst = CountryTimeZoneResolver.evaluateForNumber(
            rawNumber = "+81312345678",
            defaultCountryIso = "IN",
            nowMillis = tokyoLate,
            userZoneId = ZoneId.of("Asia/Kolkata"),
        )!!
        assertEquals(5, tokyoGuardIst.nextNineAmLocalHour)
        assertEquals(30, tokyoGuardIst.nextNineAmLocalMinute)

        // London at 14:00 GMT -> business hours (isOffHours == false)
        val londonDay = Instant.parse("2026-12-04T14:00:00Z").toEpochMilli()
        val londonDayGuard = CountryTimeZoneResolver.evaluateForNumber(
            rawNumber = "+442079460958",
            defaultCountryIso = "US",
            nowMillis = londonDay,
            userZoneId = ZoneId.of("America/New_York"),
        )!!
        assertFalse(londonDayGuard.isOffHours)
        assertEquals(14, londonDayGuard.destinationHour)

        // London pre-9AM (06:30 GMT) -> same-day 09:00 GMT = 04:00 EST
        val londonEarly = Instant.parse("2026-12-04T06:30:00Z").toEpochMilli()
        val londonEarlyGuard = CountryTimeZoneResolver.evaluateForNumber(
            rawNumber = "+442079460958",
            defaultCountryIso = "US",
            nowMillis = londonEarly,
            userZoneId = ZoneId.of("America/New_York"),
        )!!
        assertTrue(londonEarlyGuard.isOffHours)
        assertEquals(4, londonEarlyGuard.nextNineAmLocalHour)
        assertEquals(0, londonEarlyGuard.nextNineAmLocalMinute)

        // Summer DST: London BST (UTC+1) at 05:00Z = 06:00 BST -> 09:00 BST = 08:00Z = 04:00 EDT
        val londonSummer = Instant.parse("2026-07-15T05:00:00Z").toEpochMilli()
        val summerNineAmUtc = CountryTimeZoneResolver.computeNextNineAmLocalHourMinute(
            destinationZoneId = ZoneId.of("Europe/London"),
            userZoneId = ZoneId.of("UTC"),
            nowMillis = londonSummer,
        )
        assertEquals(8 to 0, summerNineAmUtc)

        // Nepal 45-minute offset (UTC+5:45): 18:00Z = 23:45 NPT -> next 09:00 NPT = 03:15Z
        val nepalNight = Instant.parse("2026-12-04T18:00:00Z").toEpochMilli()
        val nepalNineAmUtc = CountryTimeZoneResolver.computeNextNineAmLocalHourMinute(
            destinationZoneId = ZoneId.of("Asia/Kathmandu"),
            userZoneId = ZoneId.of("UTC"),
            nowMillis = nepalNight,
        )
        assertEquals(3 to 15, nepalNineAmUtc)
    }

    @Test
    fun `Suite 4 GoogleLensHelper and BusinessCardOcrParser handle Lens intents, fallbacks, multi-line OCR, extensions, and vCards`() {
        val baseContext = ApplicationProvider.getApplicationContext<Context>()
        val launched = mutableListOf<Intent>()
        val feedback = mutableListOf<String>()
        val recCtx = recordingContext(baseContext, launched)

        // Nothing installed -> returns false with polite feedback
        assertNull(GoogleLensHelper.buildLensLaunchIntent(baseContext))
        assertFalse(GoogleLensHelper.launchGoogleLens(recCtx) { feedback += it })
        assertEquals("Google Lens is not installed on this device", feedback.single())

        // Camera fallback when camera is resolvable
        feedback.clear()
        launched.clear()
        registerResolvableActivity(
            baseContext,
            GoogleLensHelper.buildCameraFallbackIntent(),
            "com.android.camera",
        )
        assertTrue(GoogleLensHelper.launchGoogleLens(recCtx) { feedback += it })
        assertEquals(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA, launched.single().action)
        assertEquals("Google Lens not found; opened Camera instead", feedback.single())

        // Google App Lens URI fallback (googleapp://lens)
        launched.clear()
        val quickSearchLens = Intent(Intent.ACTION_VIEW, Uri.parse(GoogleLensHelper.LENS_DEEP_LINK_URI)).apply {
            setPackage(GoogleLensHelper.GOOGLE_QUICK_SEARCH_BOX_PACKAGE)
        }
        registerResolvableActivity(baseContext, quickSearchLens, GoogleLensHelper.GOOGLE_QUICK_SEARCH_BOX_PACKAGE)
        assertTrue(GoogleLensHelper.launchGoogleLens(recCtx))
        assertEquals(GoogleLensHelper.GOOGLE_QUICK_SEARCH_BOX_PACKAGE, launched.single().`package`)
        assertEquals(GoogleLensHelper.LENS_DEEP_LINK_URI, launched.single().data.toString())

        // Dedicated com.google.ar.lens launch intent takes top priority
        launched.clear()
        val lensLauncherQuery = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            setPackage(GoogleLensHelper.GOOGLE_LENS_PACKAGE)
        }
        registerResolvableActivity(baseContext, lensLauncherQuery, GoogleLensHelper.GOOGLE_LENS_PACKAGE)
        assertTrue(GoogleLensHelper.launchGoogleLens(recCtx))
        assertEquals(GoogleLensHelper.GOOGLE_LENS_PACKAGE, launched.single().`package`)

        // BusinessCardOcrParser: multi-line OCR with ZIP guard, multiple phones + extension, email, address, notes
        val ocrSample = """
            Priya Sharma
            VP Engineering, Acme Robotics
            M: +1 (415) 555-0199 ext. 204 | O: +1 650-555-0144
            Email: priya@acmerobotics.example
            742 Evergreen Terrace, Suite 4B
            San Francisco, CA 94105
            https://acmerobotics.example
        """.trimIndent()

        val parsed = BusinessCardOcrParser.parse(ocrSample)
        assertNotNull(parsed)
        assertEquals("Priya Sharma", parsed!!.displayName)
        assertEquals("+14155550199;204", parsed.primaryPhone)
        assertEquals(listOf("+16505550144"), parsed.secondaryPhones)
        assertEquals("priya@acmerobotics.example", parsed.email)
        assertTrue(parsed.postalAddress.contains("742 Evergreen Terrace, Suite 4B"))
        assertTrue(parsed.postalAddress.contains("San Francisco, CA 94105"))
        assertFalse("ZIP code must not be parsed as a phone", parsed.secondaryPhones.any { it.contains("94105") })
        assertTrue(parsed.notes.contains("Alt phones: +16505550144"))
        assertTrue(parsed.notes.contains("VP Engineering, Acme Robotics"))
        assertTrue(parsed.notes.contains("https://acmerobotics.example"))

        // Single phone snippet
        val simpleCard = BusinessCardOcrParser.parse("Call +91 98765-43210")
        assertNotNull(simpleCard)
        assertEquals("+919876543210", simpleCard!!.primaryPhone)

        // Shared payload delegates .vcf to VCardCodec
        val vcfPayload = VCardCodec.exportVCard(
            PhoneContact(
                id = 1L,
                displayName = "Jordan Lee",
                phones = listOf(ContactPhone("+442079460958", "Work")),
                email = "jordan@example.co.uk",
                postalAddress = "10 Downing St, London",
            )
        )
        val fromVcf = BusinessCardOcrParser.parseSharedPayload(vcfPayload)
        assertNotNull(fromVcf)
        assertEquals("Jordan Lee", fromVcf!!.displayName)
        assertEquals("+442079460958", fromVcf.primaryPhone)
        assertEquals("jordan@example.co.uk", fromVcf.email)
        assertEquals("10 Downing St, London", fromVcf.postalAddress)

        // Empty / invalid OCR edge cases
        assertNull(BusinessCardOcrParser.parse(null))
        assertNull(BusinessCardOcrParser.parse(""))
        assertNull(BusinessCardOcrParser.parse("   \n  "))
        assertNull(BusinessCardOcrParser.parseSharedPayload(""))
        val shortDigits = BusinessCardOcrParser.parse("123")
        assertEquals("", shortDigits?.primaryPhone.orEmpty())
        assertEquals("123", shortDigits?.notes.orEmpty())
        val punctuationOnly = BusinessCardOcrParser.parse("--- ***")
        assertEquals("", punctuationOnly?.displayName.orEmpty())
        assertEquals("", punctuationOnly?.primaryPhone.orEmpty())
        assertEquals("--- ***", punctuationOnly?.notes.orEmpty())
    }

    @Test
    fun `Suite 4 ShareImportActivity parses SEND OCR text and vCard streams and routes into MainActivity bypassing role prompts`() {
        val app = ApplicationProvider.getApplicationContext<MyPhoneApplication>()
        val roleManager = app.getSystemService(RoleManager::class.java)
        shadowOf(roleManager).addAvailableRole(RoleManager.ROLE_DIALER)
        // Deliberately do NOT hold ROLE_DIALER to verify isDirectUtilityLaunch skips startup role chooser

        val tempVcf = File(app.cacheDir, "shared_test_${System.nanoTime()}.vcf")
        try {
            // 1. ACTION_SEND text/plain OCR card -> MainActivity ACTION_IMPORT_SHARED_CONTACT
            val sendTextIntent = Intent(app, ShareImportActivity::class.java).apply {
                action = Intent.ACTION_SEND
                type = "text/plain"
                putExtra(
                    Intent.EXTRA_TEXT,
                    "Aarav Patel\n+91 98765-43210\naarav@example.in\n100 MG Road, Bengaluru",
                )
            }
            val textController = Robolectric.buildActivity(ShareImportActivity::class.java, sendTextIntent).create()
            val textActivity = textController.get()
            assertTrue(textActivity.isFinishing)
            val forwarded = shadowOf(textActivity).nextStartedActivity
            assertNotNull(forwarded)
            assertEquals(MainActivity.ACTION_IMPORT_SHARED_CONTACT, forwarded!!.action)
            assertEquals("Aarav Patel", forwarded.getStringExtra(MainActivity.EXTRA_SHARED_NAME))
            assertEquals("+919876543210", forwarded.getStringExtra(MainActivity.EXTRA_SHARED_PHONE))
            assertEquals("aarav@example.in", forwarded.getStringExtra(MainActivity.EXTRA_SHARED_EMAIL))
            assertEquals("100 MG Road, Bengaluru", forwarded.getStringExtra(MainActivity.EXTRA_SHARED_ADDRESS))
            textController.destroy()

            // Drain ShareImportActivity's outbound startActivity from Robolectric instrumentation before testing MainActivity
            while (shadowOf(app).nextStartedActivity != null) { /* drain */ }
            while (shadowOf(app).nextStartedActivityForResult != null) { /* drain */ }

            // Launch MainActivity with forwarded intent and verify role prompt is skipped & pendingSharedContact populated
            val mainController = Robolectric.buildActivity(MainActivity::class.java, forwarded).setup()
            try {
                shadowOf(Looper.getMainLooper()).idle()
                val mainAct = mainController.get()
                assertNull(
                    "Share import launch must bypass startup ROLE_DIALER prompt",
                    shadowOf(mainAct).nextStartedActivityForResult,
                )
                val vm = ViewModelProvider(mainAct)[com.myphone.dialer.ui.MainViewModel::class.java]
                val pending = vm.pendingSharedContact.value
                assertNotNull(pending)
                assertEquals("Aarav Patel", pending!!.displayName)
                assertEquals("+919876543210", pending.primaryPhone)
                vm.dismissSharedContactImport()
            } finally {
                mainController.pause().stop().destroy()
                shadowOf(Looper.getMainLooper()).idle()
                shadowOf(Looper.getMainLooper()).idleFor(100L, TimeUnit.MILLISECONDS)
            }

            // 2. ACTION_SEND text/x-vcard EXTRA_STREAM + ACTION_VIEW text/vcard content:// URI
            val vcfContent = VCardCodec.exportVCard(
                PhoneContact(
                    id = 2L,
                    displayName = "Elena Vance",
                    phones = listOf(ContactPhone("+14155550177", "Mobile")),
                    email = "elena@example.com",
                    postalAddress = "500 Howard St, San Francisco",
                )
            )
            tempVcf.writeText(vcfContent, Charsets.UTF_8)
            val contentUri = Uri.parse("content://com.external.contacts.provider/vcard/elena.vcf")
            shadowOf(app.contentResolver).registerInputStream(
                contentUri,
                vcfContent.byteInputStream(Charsets.UTF_8),
            )

            val sendVcfIntent = Intent(app, ShareImportActivity::class.java).apply {
                action = Intent.ACTION_SEND
                type = "text/x-vcard"
                putExtra(Intent.EXTRA_STREAM, contentUri)
            }
            val vcfSendCtrl = Robolectric.buildActivity(ShareImportActivity::class.java, sendVcfIntent).create()
            val vcfSendFwd = shadowOf(vcfSendCtrl.get()).nextStartedActivity
            assertNotNull(vcfSendFwd)
            assertEquals("Elena Vance", vcfSendFwd!!.getStringExtra(MainActivity.EXTRA_SHARED_NAME))
            assertEquals("+14155550177", vcfSendFwd.getStringExtra(MainActivity.EXTRA_SHARED_PHONE))
            vcfSendCtrl.destroy()

            shadowOf(app.contentResolver).registerInputStream(
                contentUri,
                vcfContent.byteInputStream(Charsets.UTF_8),
            )
            val viewVcfIntent = Intent(app, ShareImportActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                setDataAndType(contentUri, "text/vcard")
            }
            val vcfViewCtrl = Robolectric.buildActivity(ShareImportActivity::class.java, viewVcfIntent).create()
            val vcfViewFwd = shadowOf(vcfViewCtrl.get()).nextStartedActivity
            assertNotNull(vcfViewFwd)
            assertEquals("Elena Vance", vcfViewFwd!!.getStringExtra(MainActivity.EXTRA_SHARED_NAME))
            assertEquals("elena@example.com", vcfViewFwd.getStringExtra(MainActivity.EXTRA_SHARED_EMAIL))
            vcfViewCtrl.destroy()

            // 3. Empty/unparseable SEND payload -> Toast & no MainActivity launch
            val emptySendIntent = Intent(app, ShareImportActivity::class.java).apply {
                action = Intent.ACTION_SEND
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, "   ")
            }
            val emptyCtrl = Robolectric.buildActivity(ShareImportActivity::class.java, emptySendIntent).create()
            val emptyAct = emptyCtrl.get()
            assertTrue(emptyAct.isFinishing)
            assertNull(shadowOf(emptyAct).nextStartedActivity)
            assertEquals("No contact details found in shared content", ShadowToast.getTextOfLatestToast())
            emptyCtrl.destroy()
            shadowOf(Looper.getMainLooper()).idle()
        } finally {
            tempVcf.delete()
        }
    }
}
