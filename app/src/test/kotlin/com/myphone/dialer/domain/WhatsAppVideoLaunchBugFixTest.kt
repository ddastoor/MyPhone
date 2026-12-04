package com.myphone.dialer.domain

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Looper
import android.provider.ContactsContract
import android.telecom.TelecomManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.domain.calllog.CallLogGrouper
import com.myphone.dialer.domain.calllog.RecentsFilter
import com.myphone.dialer.domain.telecom.VideoCallIntegrationHelper
import com.myphone.dialer.domain.telecom.VideoCallProvider
import com.myphone.dialer.domain.telecom.VideoCallResolution
import com.myphone.dialer.domain.telecom.WhatsAppIntegrationHelper
import com.myphone.dialer.ui.tabs.RecentsScreen
import com.myphone.dialer.ui.theme.MyPhoneTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
class WhatsAppVideoLaunchBugFixTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private data class RichFakeDataRow(
        val dataId: Long,
        val contactId: Long,
        val mimeType: String,
        val data1: String = "",
        val data3: String = "",
        val data4: String = "",
        val rawContactId: Long = contactId,
        val sync1: String = "",
        val displayName: String = "",
    )

    private data class FakePhoneLookupEntry(
        val rowId: Long,
        val contactId: Long,
        val displayName: String = "",
    )

    private class RichFakeContactsProvider : ContentProvider() {
        val dataRows = mutableListOf<RichFakeDataRow>()
        val phoneLookupIds = mutableListOf<Long>()
        val phoneLookupEntries = mutableListOf<FakePhoneLookupEntry>()

        override fun onCreate(): Boolean = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor {
            val uriStr = uri.toString()
            if (uriStr.startsWith(ContactsContract.PhoneLookup.CONTENT_FILTER_URI.toString())) {
                val cols = projection ?: arrayOf(ContactsContract.PhoneLookup._ID)
                val cursor = MatrixCursor(cols)
                val entries = if (phoneLookupEntries.isNotEmpty()) {
                    phoneLookupEntries
                } else {
                    phoneLookupIds.map { FakePhoneLookupEntry(rowId = it, contactId = it) }
                }
                entries.forEach { entry ->
                    cursor.addRow(
                        cols.map<String, Any?> { col ->
                            when (col) {
                                ContactsContract.PhoneLookup._ID -> entry.rowId
                                ContactsContract.PhoneLookup.CONTACT_ID -> entry.contactId
                                ContactsContract.PhoneLookup.DISPLAY_NAME -> entry.displayName
                                else -> null
                            }
                        }.toTypedArray()
                    )
                }
                return cursor
            }

            val cols = projection ?: arrayOf(
                ContactsContract.Data._ID,
                ContactsContract.Data.CONTACT_ID,
                ContactsContract.Data.RAW_CONTACT_ID,
                ContactsContract.Data.MIMETYPE,
                ContactsContract.Data.DATA1,
                ContactsContract.Data.DATA3,
                ContactsContract.Data.DATA4,
                ContactsContract.RawContacts.SYNC1,
                ContactsContract.Data.DISPLAY_NAME_PRIMARY,
            )
            val cursor = MatrixCursor(cols)
            if (uriStr.startsWith(ContactsContract.Data.CONTENT_URI.toString())) {
                val isContactIdQuery = selection?.contains("${ContactsContract.Data.CONTACT_ID} =") == true
                val isInMimeQuery = selection?.contains("IN (") == true
                val firstArg = selectionArgs?.getOrNull(0)
                val secondArg = selectionArgs?.getOrNull(1)
                dataRows.filter { row ->
                    when {
                        isContactIdQuery -> {
                            val expectedCid = firstArg?.toLongOrNull()
                            val mimeMatch = if (selection?.contains("LIKE ?") == true && secondArg != null) {
                                row.mimeType.startsWith(secondArg.removeSuffix("%"))
                            } else if (secondArg != null) {
                                row.mimeType == secondArg || row.mimeType in selectionArgs.drop(1)
                            } else {
                                true
                            }
                            (expectedCid == null || row.contactId == expectedCid) && mimeMatch
                        }
                        isInMimeQuery -> {
                            selectionArgs == null || row.mimeType in selectionArgs
                        }
                        else -> {
                            firstArg == null || row.mimeType == firstArg
                        }
                    }
                }.forEach { row ->
                    cursor.addRow(
                        cols.map<String, Any?> { col ->
                            when (col) {
                                ContactsContract.Data._ID -> row.dataId
                                ContactsContract.Data.CONTACT_ID -> row.contactId
                                ContactsContract.Data.RAW_CONTACT_ID -> row.rawContactId
                                ContactsContract.Data.MIMETYPE -> row.mimeType
                                ContactsContract.Data.DATA1 -> row.data1
                                ContactsContract.Data.DATA3 -> row.data3
                                ContactsContract.Data.DATA4 -> row.data4
                                ContactsContract.RawContacts.SYNC1 -> row.sync1
                                ContactsContract.Data.DISPLAY_NAME_PRIMARY -> row.displayName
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

    private fun registerResolvableActivity(
        context: Context,
        intent: Intent,
        pkg: String,
        cls: String = "$pkg.VideoActivity",
    ) {
        val resolveInfo = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                packageName = pkg
                name = cls
                enabled = true
                exported = true
            }
        }
        shadowOf(context.packageManager).addResolveInfoForIntent(intent, resolveInfo)
    }

    private fun assertNoCellularCallLaunched(context: Context, intents: List<Intent>) {
        intents.forEach { intent ->
            assertFalse(intent.action == Intent.ACTION_CALL)
            assertFalse(intent.action == Intent.ACTION_DIAL)
            assertFalse(
                intent.action == Intent.ACTION_VIEW &&
                    intent.data?.scheme == "tel" &&
                    intent.`package`.isNullOrBlank(),
            )
        }
        val tm = context.getSystemService(TelecomManager::class.java)
        assertTrue(shadowOf(tm).allOutgoingCalls.isEmpty())
    }

    @Test
    fun `unmerged or null contactId resolves WhatsApp video Data row via JID and PhoneLookup`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val fakeProvider = RichFakeContactsProvider()
        val previousProvider = ShadowContentResolver.getProvider(ContactsContract.Data.CONTENT_URI)

        try {
            ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, fakeProvider)
            shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS)

            // WhatsApp raw contact sits under a different contactId (88L) with JID DATA1 than caller's contactId (10L or null)
            fakeProvider.dataRows += RichFakeDataRow(
                dataId = 412L,
                contactId = 88L,
                mimeType = VideoCallIntegrationHelper.MIME_WHATSAPP_VIDEO_CALL,
                data1 = "919892046247@s.whatsapp.net",
                data3 = "Video call +91 98920 46247",
            )

            // 1. Step C (DATA1 JID lookup) finds Data row 412 even when contactId=null or 10L
            val foundNull = VideoCallIntegrationHelper.lookupWhatsAppVideoDataRow(
                context = app,
                contactId = null,
                packageName = VideoCallIntegrationHelper.WHATSAPP_PACKAGE,
                rawNumber = "+919892046247",
                defaultCountryIso = "IN",
            )
            assertNotNull(foundNull)
            assertEquals("content://com.android.contacts/data/412", foundNull!!.first.toString())
            assertEquals(VideoCallIntegrationHelper.MIME_WHATSAPP_VIDEO_CALL, foundNull.second)

            val foundMismatchCid = VideoCallIntegrationHelper.lookupWhatsAppVideoDataRow(
                context = app,
                contactId = 10L,
                packageName = VideoCallIntegrationHelper.WHATSAPP_PACKAGE,
                rawNumber = "09892046247",
                defaultCountryIso = "IN",
            )
            assertNotNull(foundMismatchCid)
            assertEquals("content://com.android.contacts/data/412", foundMismatchCid!!.first.toString())

            // WhatsAppIntegrationHelper also benefits when preferVideo = true
            val helperRow = WhatsAppIntegrationHelper.lookupWhatsAppDataRow(
                context = app,
                contactId = 10L,
                preferVideo = true,
                rawNumber = "+919892046247",
                defaultCountryIso = "IN",
            )
            assertNotNull(helperRow)
            assertEquals("content://com.android.contacts/data/412", helperRow!!.first.toString())
        } finally {
            ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, previousProvider)
            shadowOf(app).denyPermissions(Manifest.permission.READ_CONTACTS)
        }
    }

    @Test
    fun `launching ContactsContract Data video target from host Activity uses startActivity without NEW_TASK and with URI read grant`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val fakeProvider = RichFakeContactsProvider()
        val previousProvider = ShadowContentResolver.getProvider(ContactsContract.Data.CONTENT_URI)
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()

        try {
            ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, fakeProvider)
            shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS)
            fakeProvider.dataRows += RichFakeDataRow(
                dataId = 515L,
                contactId = 77L,
                mimeType = VideoCallIntegrationHelper.MIME_WHATSAPP_VIDEO_CALL,
                data1 = "919892046247@s.whatsapp.net",
            )

            val dataIntent = VideoCallIntegrationHelper.buildWhatsAppVideoIntent(
                context = app,
                rawNumber = "+919892046247",
                contactId = 77L,
                defaultCountryIso = "IN",
            )!!
            registerResolvableActivity(app, dataIntent, VideoCallIntegrationHelper.WHATSAPP_PACKAGE)

            val resolution = VideoCallIntegrationHelper.resolveVideoCall(
                context = activity,
                rawNumber = "+919892046247",
                contactId = 77L,
                defaultCountryIso = "IN",
            )
            assertTrue(resolution is VideoCallResolution.SingleTarget)
            val target = (resolution as VideoCallResolution.SingleTarget).target
            assertEquals(VideoCallProvider.WHATSAPP_VIDEO, target.provider)

            assertTrue(VideoCallIntegrationHelper.launchVideoCallTarget(activity, target))

            val launched = shadowOf(activity).nextStartedActivity
            assertNotNull("Expected hostActivity.startActivity matching QuickContactActivity behavior", launched)
            assertFalse(
                "Must use startActivity (-1), not custom startActivityForResult request code",
                shadowOf(activity).nextStartedActivityForResult?.requestCode == VideoCallIntegrationHelper.REQUEST_CODE_VIDEO_CALL,
            )
            assertEquals(VideoCallIntegrationHelper.WHATSAPP_PACKAGE, launched!!.`package`)
            assertEquals("content://com.android.contacts/data/515", launched.data.toString())
            assertEquals(VideoCallIntegrationHelper.MIME_WHATSAPP_VIDEO_CALL, launched.type)
            assertEquals(0, launched.flags and Intent.FLAG_ACTIVITY_NEW_TASK)
            assertTrue((launched.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
            assertNoCellularCallLaunched(app, listOf(launched))
        } finally {
            ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, previousProvider)
            shadowOf(app).denyPermissions(Manifest.permission.READ_CONTACTS)
        }
    }

    @Test
    fun `when no Data row exists and whatsapp scheme is resolvable resolveWhatsAppTarget prefers whatsapp scheme over wa me`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val waSchemeIntent = Intent(Intent.ACTION_VIEW, Uri.parse("whatsapp://send?phone=919892046247"))
            .setPackage(VideoCallIntegrationHelper.WHATSAPP_PACKAGE)
        val waMeIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/919892046247"))
            .setPackage(VideoCallIntegrationHelper.WHATSAPP_PACKAGE)
        registerResolvableActivity(app, waSchemeIntent, VideoCallIntegrationHelper.WHATSAPP_PACKAGE)
        registerResolvableActivity(app, waMeIntent, VideoCallIntegrationHelper.WHATSAPP_PACKAGE)

        val resolution = VideoCallIntegrationHelper.resolveVideoCall(
            context = app,
            rawNumber = "+919892046247",
            contactId = null,
            defaultCountryIso = "IN",
        )
        assertTrue(resolution is VideoCallResolution.SingleTarget)
        val target = (resolution as VideoCallResolution.SingleTarget).target
        assertEquals(VideoCallProvider.WHATSAPP_VIDEO, target.provider)
        assertEquals("whatsapp://send?phone=919892046247", target.launchIntent.data.toString())
        assertEquals(VideoCallIntegrationHelper.WHATSAPP_PACKAGE, target.launchIntent.`package`)
    }

    @Test
    fun `runtime SecurityException on Data row falls back to whatsapp scheme automatically`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val waSchemeIntent = Intent(Intent.ACTION_VIEW, Uri.parse("whatsapp://send?phone=919892046247"))
            .setPackage(VideoCallIntegrationHelper.WHATSAPP_PACKAGE)
        registerResolvableActivity(app, waSchemeIntent, VideoCallIntegrationHelper.WHATSAPP_PACKAGE)

        val launched = mutableListOf<Intent>()
        val throwingDataCtx = object : ContextWrapper(app) {
            override fun startActivity(intent: Intent) {
                if (intent.data?.scheme == "content") {
                    throw SecurityException("Requires caller identity")
                }
                launched += intent
            }
        }

        val dataTarget = com.myphone.dialer.domain.telecom.VideoCallTarget(
            provider = VideoCallProvider.WHATSAPP_VIDEO,
            packageName = VideoCallIntegrationHelper.WHATSAPP_PACKAGE,
            displayName = VideoCallProvider.WHATSAPP_VIDEO.label,
            launchIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(
                    Uri.parse("content://com.android.contacts/data/999"),
                    VideoCallIntegrationHelper.MIME_WHATSAPP_VIDEO_CALL,
                )
                setPackage(VideoCallIntegrationHelper.WHATSAPP_PACKAGE)
            },
            e164Number = "+919892046247",
        )

        assertTrue(VideoCallIntegrationHelper.launchVideoCallTarget(throwingDataCtx, dataTarget))
        assertEquals(1, launched.size)
        assertEquals("whatsapp://send?phone=919892046247", launched.single().data.toString())
        assertEquals(VideoCallIntegrationHelper.WHATSAPP_PACKAGE, launched.single().`package`)
        assertNoCellularCallLaunched(app, launched)
    }

    @Test
    fun `RecentsScreen chooser launches WhatsApp Video for Khushnaz +919892046247 on host Activity without cellular call`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val meetIntent = Intent(VideoCallIntegrationHelper.ACTION_MEET_CALL, Uri.parse("tel:+919892046247"))
            .setPackage(VideoCallIntegrationHelper.GOOGLE_MEET_PACKAGE)
            .putExtra(VideoCallIntegrationHelper.EXTRA_MEET_IS_AUDIO_ONLY, false)
        val waIntent = Intent(Intent.ACTION_VIEW, Uri.parse("whatsapp://send?phone=919892046247"))
            .setPackage(VideoCallIntegrationHelper.WHATSAPP_PACKAGE)
        registerResolvableActivity(app, meetIntent, VideoCallIntegrationHelper.GOOGLE_MEET_PACKAGE)
        registerResolvableActivity(app, waIntent, VideoCallIntegrationHelper.WHATSAPP_PACKAGE)

        val entry = CallLogEntry(
            id = 601L,
            number = "+919892046247",
            cachedName = "Khushnaz",
            type = CallDirectionType.OUTGOING,
            timestampMillis = System.currentTimeMillis(),
        )
        var cellularCalls = 0
        var hostActivity: Activity? = null

        composeRule.setContent {
            hostActivity = LocalContext.current as? Activity
            CompositionLocalProvider(LocalContext provides composeRule.activity) {
                MyPhoneTheme(dynamicColor = false) {
                    RecentsScreen(
                        groupedCalls = CallLogGrouper.group(listOf(entry)),
                        activeFilter = RecentsFilter.ALL,
                        onSelectFilter = {},
                        onCallNumber = { cellularCalls++ },
                        onMessageNumber = {},
                        onEditBeforeCall = {},
                        onCreateContact = {},
                        onBlockWithPattern = {},
                        onDeleteCallEntry = {},
                        defaultCountryIso = "IN",
                    )
                }
            }
        }

        // Clear any pre-existing started activities
        while (shadowOf(composeRule.activity).nextStartedActivity != null) { /* drain */ }

        composeRule.onNodeWithText("Khushnaz").performClick()
        composeRule.onNodeWithTag("recent_action_meet_video_601").performScrollTo().performClick()
        composeRule.onNodeWithTag("video_call_chooser_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("video_call_option_whatsapp").performClick()
        composeRule.onNodeWithTag("video_call_chooser_dialog").assertDoesNotExist()

        val started = shadowOf(composeRule.activity).nextStartedActivity
        assertNotNull("Expected WhatsApp video intent to launch on host Activity", started)
        assertEquals(VideoCallIntegrationHelper.WHATSAPP_PACKAGE, started!!.`package`)
        assertEquals("whatsapp://send?phone=919892046247", started.data.toString())
        assertEquals(0, started.flags and Intent.FLAG_ACTIVITY_NEW_TASK)
        assertEquals(0, cellularCalls)
        assertNoCellularCallLaunched(app, listOf(started))
        assertNotNull(hostActivity ?: composeRule.activity)
    }

    @Test
    fun `PhoneLookup CONTACT_ID diverging from PhoneLookup _ID still resolves WhatsApp video Data row`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val fakeProvider = RichFakeContactsProvider()
        val previousProvider = ShadowContentResolver.getProvider(ContactsContract.Data.CONTENT_URI)

        try {
            ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, fakeProvider)
            shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS)

            // PhoneLookup._ID is 9999L (phone data row), while PhoneLookup.CONTACT_ID is 77L (aggregate contact)
            fakeProvider.phoneLookupEntries += FakePhoneLookupEntry(rowId = 9999L, contactId = 77L)
            fakeProvider.dataRows += RichFakeDataRow(
                dataId = 601L,
                contactId = 77L,
                mimeType = VideoCallIntegrationHelper.MIME_WHATSAPP_VIDEO_CALL,
                data1 = "anonymous_lid@lid",
                data3 = "Video call",
            )

            val found = VideoCallIntegrationHelper.lookupWhatsAppVideoDataRow(
                context = app,
                contactId = null,
                packageName = VideoCallIntegrationHelper.WHATSAPP_PACKAGE,
                rawNumber = "+918928389079",
                defaultCountryIso = "IN",
            )
            assertNotNull(found)
            assertEquals("content://com.android.contacts/data/601", found!!.first.toString())
        } finally {
            ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, previousProvider)
            shadowOf(app).denyPermissions(Manifest.permission.READ_CONTACTS)
        }
    }

    @Test
    fun `WhatsApp lid DATA1 with spaced Indian number in DATA3 resolves video Data row without falling back to chat`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val fakeProvider = RichFakeContactsProvider()
        val previousProvider = ShadowContentResolver.getProvider(ContactsContract.Data.CONTENT_URI)

        try {
            ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, fakeProvider)
            shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS)

            // Unmerged WhatsApp raw contact with opaque @lid JID and formatted spaced number in DATA3
            fakeProvider.dataRows += RichFakeDataRow(
                dataId = 702L,
                contactId = 300L,
                mimeType = VideoCallIntegrationHelper.MIME_WHATSAPP_VIDEO_CALL,
                data1 = "18492038491029@lid",
                data3 = "Video call +91\u00A089283 89079",
            )

            val dataIntent = VideoCallIntegrationHelper.buildWhatsAppVideoIntent(
                context = app,
                rawNumber = "+918928389079",
                contactId = 10L,
                defaultCountryIso = "IN",
            )
            assertNotNull(dataIntent)
            assertEquals("content://com.android.contacts/data/702", dataIntent!!.data.toString())
            assertEquals(VideoCallIntegrationHelper.MIME_WHATSAPP_VIDEO_CALL, dataIntent.type)
        } finally {
            ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, previousProvider)
            shadowOf(app).denyPermissions(Manifest.permission.READ_CONTACTS)
        }
    }

    @Test
    fun `pure lid video Data row with digitless DATA3 bridges via sibling RAW_CONTACT_ID profile row and contactName`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val fakeProvider = RichFakeContactsProvider()
        val previousProvider = ShadowContentResolver.getProvider(ContactsContract.Data.CONTENT_URI)

        try {
            ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, fakeProvider)
            shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS)

            // Case 1: Sibling RAW_CONTACT_ID profile row holds phone while video.call has opaque @lid + "Video call"
            fakeProvider.dataRows += RichFakeDataRow(
                dataId = 801L,
                contactId = 500L,
                rawContactId = 5001L,
                mimeType = VideoCallIntegrationHelper.MIME_WHATSAPP_VIDEO_CALL,
                data1 = "998877665544@lid",
                data3 = "Video call",
                displayName = "Alpha Contact",
            )
            fakeProvider.dataRows += RichFakeDataRow(
                dataId = 802L,
                contactId = 500L,
                rawContactId = 5001L,
                mimeType = VideoCallIntegrationHelper.MIME_WHATSAPP_PROFILE,
                data1 = "918928389079@s.whatsapp.net",
                data3 = "Message +91 89283 89079",
            )

            val viaSibling = VideoCallIntegrationHelper.lookupWhatsAppVideoDataRow(
                context = app,
                contactId = null,
                packageName = VideoCallIntegrationHelper.WHATSAPP_PACKAGE,
                rawNumber = "+918928389079",
                defaultCountryIso = "IN",
            )
            assertNotNull(viaSibling)
            assertEquals("content://com.android.contacts/data/801", viaSibling!!.first.toString())

            // Case 2: No digits in ANY WhatsApp row, matched by unique contactName DISPLAY_NAME_PRIMARY
            fakeProvider.dataRows.clear()
            fakeProvider.dataRows += RichFakeDataRow(
                dataId = 803L,
                contactId = 600L,
                rawContactId = 6001L,
                mimeType = VideoCallIntegrationHelper.MIME_WHATSAPP_VIDEO_CALL,
                data1 = "opaque_user_lid@lid",
                data3 = "Video call",
                displayName = "Rohan Kapadia",
            )

            val viaName = VideoCallIntegrationHelper.lookupWhatsAppVideoDataRow(
                context = app,
                contactId = null,
                packageName = VideoCallIntegrationHelper.WHATSAPP_PACKAGE,
                rawNumber = "+918928389079",
                defaultCountryIso = "IN",
                contactName = "Rohan Kapadia",
            )
            assertNotNull(viaName)
            assertEquals("content://com.android.contacts/data/803", viaName!!.first.toString())
        } finally {
            ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, previousProvider)
            shadowOf(app).denyPermissions(Manifest.permission.READ_CONTACTS)
        }
    }

    @Test
    fun `multi-number contact prefers the WhatsApp video Data row matching the tapped phone number`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val fakeProvider = RichFakeContactsProvider()
        val previousProvider = ShadowContentResolver.getProvider(ContactsContract.Data.CONTENT_URI)

        try {
            ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, fakeProvider)
            shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS)

            fakeProvider.dataRows += RichFakeDataRow(
                dataId = 901L,
                contactId = 77L,
                mimeType = VideoCallIntegrationHelper.MIME_WHATSAPP_VIDEO_CALL,
                data1 = "919820011111@s.whatsapp.net",
                data3 = "Video call +91 98200 11111",
            )
            fakeProvider.dataRows += RichFakeDataRow(
                dataId = 902L,
                contactId = 77L,
                mimeType = VideoCallIntegrationHelper.MIME_WHATSAPP_VIDEO_CALL,
                data1 = "918928389079@s.whatsapp.net",
                data3 = "Video call +91 89283 89079",
            )

            val found = VideoCallIntegrationHelper.lookupWhatsAppVideoDataRow(
                context = app,
                contactId = 77L,
                packageName = VideoCallIntegrationHelper.WHATSAPP_PACKAGE,
                rawNumber = "+918928389079",
                defaultCountryIso = "IN",
            )
            assertNotNull(found)
            assertEquals("content://com.android.contacts/data/902", found!!.first.toString())
        } finally {
            ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, previousProvider)
            shadowOf(app).denyPermissions(Manifest.permission.READ_CONTACTS)
        }
    }

    @Test
    fun `missing CALL_PHONE SecurityException requests permission instead of silently falling back to text chat`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS)
        shadowOf(app).denyPermissions(Manifest.permission.CALL_PHONE)

        val waSchemeIntent = Intent(Intent.ACTION_VIEW, Uri.parse("whatsapp://send?phone=918928389079"))
            .setPackage(VideoCallIntegrationHelper.WHATSAPP_PACKAGE)
        registerResolvableActivity(app, waSchemeIntent, VideoCallIntegrationHelper.WHATSAPP_PACKAGE)

        val launched = mutableListOf<Intent>()
        val requestedPerms = mutableListOf<List<String>>()
        val throwingDataCtx = object : ContextWrapper(app) {
            override fun startActivity(intent: Intent) {
                if (intent.data?.scheme == "content") {
                    throw SecurityException("Permission Denial: requires CALL_PHONE")
                }
                launched += intent
            }
        }

        val dataTarget = com.myphone.dialer.domain.telecom.VideoCallTarget(
            provider = VideoCallProvider.WHATSAPP_VIDEO,
            packageName = VideoCallIntegrationHelper.WHATSAPP_PACKAGE,
            displayName = VideoCallProvider.WHATSAPP_VIDEO.label,
            launchIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(
                    Uri.parse("content://com.android.contacts/data/999"),
                    VideoCallIntegrationHelper.MIME_WHATSAPP_VIDEO_CALL,
                )
                setPackage(VideoCallIntegrationHelper.WHATSAPP_PACKAGE)
            },
            e164Number = "+918928389079",
            rawNumber = "+918928389079",
            defaultCountryIso = "IN",
        )

        val result = VideoCallIntegrationHelper.launchVideoCallTarget(
            context = throwingDataCtx,
            target = dataTarget,
            onNeedPermissions = { perms -> requestedPerms += perms.toList() },
        )
        assertFalse(result)
        assertEquals(listOf(listOf(Manifest.permission.CALL_PHONE)), requestedPerms)
        assertTrue("Must NOT silently fall back to whatsapp://send chat before CALL_PHONE prompt", launched.isEmpty())
    }

    @Test
    fun `translucent CallContactLandingActivity silent finish ON_PAUSE to ON_RESUME without ON_STOP opens whatsapp send fallback`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val fakeProvider = RichFakeContactsProvider()
        val previousProvider = ShadowContentResolver.getProvider(ContactsContract.Data.CONTENT_URI)
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        try {
            ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, fakeProvider)
            shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE)
            fakeProvider.dataRows += RichFakeDataRow(
                dataId = 515L,
                contactId = 77L,
                mimeType = VideoCallIntegrationHelper.MIME_WHATSAPP_VIDEO_CALL,
                data1 = "918928389079@s.whatsapp.net",
            )

            val dataIntent = VideoCallIntegrationHelper.buildWhatsAppVideoIntent(
                context = app,
                rawNumber = "+918928389079",
                contactId = 77L,
                defaultCountryIso = "IN",
            )!!
            registerResolvableActivity(app, dataIntent, VideoCallIntegrationHelper.WHATSAPP_PACKAGE)
            val waChatIntent = Intent(Intent.ACTION_VIEW, Uri.parse("whatsapp://send?phone=918928389079"))
                .setPackage(VideoCallIntegrationHelper.WHATSAPP_PACKAGE)
            registerResolvableActivity(app, waChatIntent, VideoCallIntegrationHelper.WHATSAPP_PACKAGE)

            val resolution = VideoCallIntegrationHelper.resolveVideoCall(
                context = activity,
                rawNumber = "+918928389079",
                contactId = 77L,
                defaultCountryIso = "IN",
            )
            assertTrue(resolution is VideoCallResolution.SingleTarget)
            val target = (resolution as VideoCallResolution.SingleTarget).target
            val feedbacks = mutableListOf<String>()

            assertTrue(VideoCallIntegrationHelper.launchVideoCallTarget(activity, target, onFeedback = { feedbacks += it }))

            val firstIntent = shadowOf(activity).nextStartedActivity
            assertNotNull(firstIntent)
            assertEquals("content://com.android.contacts/data/515", firstIntent!!.data.toString())

            // Simulate translucent CallContactLandingActivity aborting & calling finish() before ON_STOP
            controller.pause().resume()
            shadowOf(Looper.getMainLooper()).idle()

            val fallbackIntent = shadowOf(activity).nextStartedActivity
            assertNotNull("Expected automatic whatsapp://send recovery after silent finish", fallbackIntent)
            assertEquals(Intent.ACTION_VIEW, fallbackIntent!!.action)
            assertEquals("whatsapp://send?phone=918928389079", fallbackIntent.data.toString())
            assertEquals(VideoCallIntegrationHelper.WHATSAPP_PACKAGE, fallbackIntent.`package`)
            assertTrue((fallbackIntent.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
            assertTrue(feedbacks.contains("Tap the video icon at top right in WhatsApp to start video call"))
            assertNoCellularCallLaunched(app, listOf(firstIntent, fallbackIntent))
        } finally {
            controller.pause().stop().destroy()
            ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, previousProvider)
            shadowOf(app).denyPermissions(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE)
        }
    }

    @Test
    fun `full screen WhatsApp call that triggers ON_STOP cancels watchdog and does not launch duplicate chat intent`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val fakeProvider = RichFakeContactsProvider()
        val previousProvider = ShadowContentResolver.getProvider(ContactsContract.Data.CONTENT_URI)
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        try {
            ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, fakeProvider)
            shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE)
            fakeProvider.dataRows += RichFakeDataRow(
                dataId = 516L,
                contactId = 78L,
                mimeType = VideoCallIntegrationHelper.MIME_WHATSAPP_VIDEO_CALL,
                data1 = "918928389079@s.whatsapp.net",
            )

            val dataIntent = VideoCallIntegrationHelper.buildWhatsAppVideoIntent(
                context = app,
                rawNumber = "+918928389079",
                contactId = 78L,
                defaultCountryIso = "IN",
            )!!
            registerResolvableActivity(app, dataIntent, VideoCallIntegrationHelper.WHATSAPP_PACKAGE)
            val waChatIntent = Intent(Intent.ACTION_VIEW, Uri.parse("whatsapp://send?phone=918928389079"))
                .setPackage(VideoCallIntegrationHelper.WHATSAPP_PACKAGE)
            registerResolvableActivity(app, waChatIntent, VideoCallIntegrationHelper.WHATSAPP_PACKAGE)

            val resolution = VideoCallIntegrationHelper.resolveVideoCall(
                context = activity,
                rawNumber = "+918928389079",
                contactId = 78L,
                defaultCountryIso = "IN",
            )
            val target = (resolution as VideoCallResolution.SingleTarget).target
            val feedbacks = mutableListOf<String>()

            assertTrue(VideoCallIntegrationHelper.launchVideoCallTarget(activity, target, onFeedback = { feedbacks += it }))
            val firstIntent = shadowOf(activity).nextStartedActivity
            assertNotNull(firstIntent)
            assertEquals("content://com.android.contacts/data/516", firstIntent!!.data.toString())

            // Full-screen WhatsApp call pushes MyPhone through ON_STOP -> later user ends call and returns
            controller.pause().stop().start().resume()
            shadowOf(Looper.getMainLooper()).idle()

            assertNull("Must NOT launch duplicate fallback after real full-screen call (ON_STOP)", shadowOf(activity).nextStartedActivity)
            assertTrue(feedbacks.isEmpty())
        } finally {
            controller.pause().stop().destroy()
            ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, previousProvider)
            shadowOf(app).denyPermissions(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE)
        }
    }
}
