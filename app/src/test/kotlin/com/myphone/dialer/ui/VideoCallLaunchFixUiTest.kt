package com.myphone.dialer.ui

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.ResolveInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.ContactsContract
import android.telecom.Call
import android.telecom.TelecomManager
import android.view.View
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.LayoutInfo
import androidx.compose.ui.platform.InspectableValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.isDebugInspectorInfoEnabled
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.data.ContactPhone
import com.myphone.dialer.data.ContactSortOrder
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.data.ThemeMode
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.domain.calllog.CallLogGrouper
import com.myphone.dialer.domain.calllog.RecentsFilter
import com.myphone.dialer.domain.telecom.VideoCallIntegrationHelper
import com.myphone.dialer.telecom.InCallUiState
import com.myphone.dialer.telecom.ManagedCallUi
import com.myphone.dialer.ui.incall.InCallScreen
import com.myphone.dialer.ui.tabs.ContactDetailSheet
import com.myphone.dialer.ui.tabs.ContactsScreen
import com.myphone.dialer.ui.tabs.RecentsScreen
import com.myphone.dialer.ui.theme.MyPhoneTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import org.robolectric.shadows.ShadowToast
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
class VideoCallLaunchFixUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private data class FakeDataRow(
        val dataId: Long,
        val contactId: Long,
        val mimeType: String,
    )

    private class FakeContactsDataProvider : ContentProvider() {
        val rows = mutableListOf<FakeDataRow>()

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
                val expectedContactId = selectionArgs?.getOrNull(0)?.toLongOrNull()
                val mimeArg = selectionArgs?.getOrNull(1)
                rows.filter { row ->
                    val contactMatch = expectedContactId == null || row.contactId == expectedContactId
                    val mimeMatch = when {
                        mimeArg == null -> true
                        mimeArg.endsWith("%") -> row.mimeType.startsWith(mimeArg.removeSuffix("%"))
                        else -> row.mimeType == mimeArg
                    }
                    contactMatch && mimeMatch
                }.forEach { row ->
                    cursor.addRow(
                        cols.map<String, Any?> { col ->
                            when (col) {
                                ContactsContract.Data._ID -> row.dataId
                                ContactsContract.Data.MIMETYPE -> row.mimeType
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
    ): Context = object : ContextWrapper(base) {
        override fun startActivity(intent: Intent) {
            launched += intent
        }

        override fun startActivity(intent: Intent, options: Bundle?) {
            startActivity(intent)
        }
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

    private fun registerInstalledLauncherApp(
        context: Context,
        packageName: String,
        activityName: String = "$packageName.MainActivity",
    ) {
        val shadowPm = shadowOf(context.packageManager)
        val component = ComponentName(packageName, activityName)
        val addedActivity = shadowPm.addActivityIfNotPresent(component)
        addedActivity.enabled = true
        addedActivity.exported = true
        val appInfo = (addedActivity.applicationInfo ?: ApplicationInfo()).apply {
            this.packageName = packageName
            enabled = true
        }
        addedActivity.applicationInfo = appInfo
        shadowPm.getInternalMutablePackageInfo(packageName).apply {
            this.packageName = packageName
            this.applicationInfo = appInfo
        }
        shadowPm.addIntentFilterForActivity(
            component,
            IntentFilter(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            },
        )
    }

    private fun registerMeetCallHandler(
        context: Context,
        e164Number: String,
        pkg: String = VideoCallIntegrationHelper.GOOGLE_MEET_PACKAGE,
    ) {
        val intent = Intent(VideoCallIntegrationHelper.ACTION_MEET_CALL, Uri.parse("tel:$e164Number")).apply {
            setPackage(pkg)
            putExtra(VideoCallIntegrationHelper.EXTRA_MEET_IS_AUDIO_ONLY, false)
        }
        registerResolvableActivity(context, intent, pkg)
    }

    private fun registerWhatsAppWaMeHandler(
        context: Context,
        e164Number: String,
        pkg: String = VideoCallIntegrationHelper.WHATSAPP_PACKAGE,
    ) {
        val digits = e164Number.removePrefix("+")
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$digits")).apply {
            setPackage(pkg)
        }
        registerResolvableActivity(context, intent, pkg)
    }

    private fun registerCarrierDialAndCallHandlers(context: Context, e164Number: String) {
        registerResolvableActivity(
            context,
            Intent(Intent.ACTION_CALL, Uri.parse("tel:$e164Number")),
            "com.android.server.telecom",
        )
        registerResolvableActivity(
            context,
            Intent(Intent.ACTION_DIAL, Uri.parse("tel:$e164Number")),
            "com.android.dialer",
        )
        registerResolvableActivity(
            context,
            Intent(Intent.ACTION_VIEW, Uri.parse("tel:$e164Number")),
            "com.android.dialer",
        )
    }

    private fun targetPackageOf(intent: Intent): String? =
        intent.`package`?.takeIf { it.isNotBlank() } ?: intent.component?.packageName

    private fun assertNoCellularCallLaunched(intents: List<Intent>, context: Context) {
        intents.forEach { intent ->
            assertFalse("Must NEVER launch ACTION_CALL: $intent", intent.action == Intent.ACTION_CALL)
            assertFalse("Must NEVER launch ACTION_DIAL: $intent", intent.action == Intent.ACTION_DIAL)
            assertFalse(
                "Must NEVER launch un-targeted tel: ACTION_VIEW: $intent",
                intent.action == Intent.ACTION_VIEW &&
                    intent.data?.scheme == "tel" &&
                    targetPackageOf(intent).isNullOrBlank(),
            )
        }
        val telecomManager = context.getSystemService(TelecomManager::class.java)
        assertTrue(
            "TelecomManager.placeCall must NEVER be invoked for video calls",
            shadowOf(telecomManager).allOutgoingCalls.isEmpty(),
        )
    }

    // -------------------------------------------------------------------------
    // RecentsScreen tests
    // -------------------------------------------------------------------------

    @Test
    fun `RecentsScreen - both Google Meet and WhatsApp installed opens video_call_chooser_dialog and launches picked app with zero cellular calls`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.CALL_PHONE)
        registerMeetCallHandler(app, "+14155550101")
        registerWhatsAppWaMeHandler(app, "+14155550101")
        registerMeetCallHandler(app, "+14155550202")
        registerWhatsAppWaMeHandler(app, "+14155550202")
        registerCarrierDialAndCallHandlers(app, "+14155550101")
        registerCarrierDialAndCallHandlers(app, "+14155550202")

        val launched = mutableListOf<Intent>()
        var callClicks = 0
        val now = System.currentTimeMillis()
        val entries = listOf(
            CallLogEntry(
                id = 1L,
                number = "+1 (415) 555-0101",
                cachedName = "Alice",
                type = CallDirectionType.INCOMING,
                timestampMillis = now,
            ),
            CallLogEntry(
                id = 2L,
                number = "+14155550202",
                cachedName = "Older Caller",
                type = CallDirectionType.OUTGOING,
                timestampMillis = now - 3L * 86_400_000L,
            ),
        )

        try {
            composeRule.setContent {
                val baseContext = LocalContext.current
                val recCtx = recordingContext(baseContext, launched)
                CompositionLocalProvider(LocalContext provides recCtx) {
                    MyPhoneTheme(dynamicColor = false) {
                        RecentsScreen(
                            groupedCalls = com.myphone.dialer.TestCallLogGrouping.group(entries),
                            activeFilter = RecentsFilter.ALL,
                            onSelectFilter = {},
                            onCallNumber = { callClicks++ },
                            onMessageNumber = {},
                            onEditBeforeCall = {},
                            onCreateContact = {},
                            onBlockWithPattern = {},
                            onDeleteCallEntry = {},
                            defaultCountryIso = "US",
                        )
                    }
                }
            }

            // Expand Today row -> tap Meet Video -> chooser opens without launching anything yet
            composeRule.onNodeWithText("Alice").performClick()
            withShortDialogIdleTimeout {
                composeRule.onNodeWithTag("recent_action_meet_video_1").performScrollTo().performClick()
                assertTrue("Chooser must not launch before user picks", launched.isEmpty())
                composeRule.onNodeWithTag("video_call_chooser_dialog").assertIsDisplayed()
                composeRule.onNodeWithTag("video_call_option_meet").assertIsDisplayed()
                composeRule.onNodeWithTag("video_call_option_whatsapp").assertIsDisplayed()
                composeRule.onNodeWithTag("video_call_chooser_cancel").assertIsDisplayed()
                assertNoEmojisInSemanticsTree()

                // Cancel dismisses without launching
                composeRule.onNodeWithTag("video_call_chooser_cancel").performClick()
                composeRule.onNodeWithTag("video_call_chooser_dialog").assertDoesNotExist()
                assertTrue(launched.isEmpty())

                // Re-open modal and pick Google Meet
                composeRule.onNodeWithText("Alice").performClick()
                composeRule.onNodeWithTag("recent_action_meet_video_1").performScrollTo().performClick()
                composeRule.onNodeWithTag("video_call_option_meet").performClick()
            }
            composeRule.onNodeWithTag("video_call_chooser_dialog").assertDoesNotExist()
            assertEquals(1, launched.size)
            assertEquals(VideoCallIntegrationHelper.GOOGLE_MEET_PACKAGE, launched.single().`package`)
            assertEquals(VideoCallIntegrationHelper.ACTION_MEET_CALL, launched.single().action)
            assertEquals(Uri.parse("tel:+14155550101"), launched.single().data)
            assertFalse(launched.single().getBooleanExtra(VideoCallIntegrationHelper.EXTRA_MEET_IS_AUDIO_ONLY, true))
            assertNoCellularCallLaunched(launched, app)

            // Re-open and pick WhatsApp Video
            launched.clear()
            withShortDialogIdleTimeout {
                composeRule.onNodeWithText("Alice").performClick()
                composeRule.onNodeWithTag("recent_action_meet_video_1").performScrollTo().performClick()
                composeRule.onNodeWithTag("video_call_option_whatsapp").performClick()
            }
            composeRule.onNodeWithTag("video_call_chooser_dialog").assertDoesNotExist()
            assertEquals(1, launched.size)
            assertEquals(VideoCallIntegrationHelper.WHATSAPP_PACKAGE, launched.single().`package`)
            assertEquals(Intent.ACTION_VIEW, launched.single().action)
            assertEquals(Uri.parse("https://wa.me/14155550101"), launched.single().data)
            assertNoCellularCallLaunched(launched, app)

            // Older section row also routes through the unified chooser
            launched.clear()
            composeRule.onNodeWithText("Older Caller").performClick()
            withShortDialogIdleTimeout {
                composeRule.onNodeWithTag("recent_action_meet_video_2").performScrollTo().performClick()
                composeRule.onNodeWithTag("video_call_chooser_dialog").assertIsDisplayed()
                composeRule.onNodeWithTag("video_call_option_meet").performClick()
            }
            assertEquals(VideoCallIntegrationHelper.GOOGLE_MEET_PACKAGE, launched.single().`package`)
            assertEquals(0, callClicks)
            assertNoCellularCallLaunched(launched, app)
        } finally {
            shadowOf(app).denyPermissions(Manifest.permission.CALL_PHONE)
        }
    }

    @Test
    fun `RecentsScreen - only Google Meet installed launches Google Meet directly without cellular fallback`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.CALL_PHONE)
        registerMeetCallHandler(app, "+14155550101")
        registerCarrierDialAndCallHandlers(app, "+14155550101")

        val launched = mutableListOf<Intent>()
        var callClicks = 0
        val entries = listOf(
            CallLogEntry(
                id = 1L,
                number = "+14155550101",
                cachedName = "Alice",
                type = CallDirectionType.INCOMING,
                timestampMillis = System.currentTimeMillis(),
            )
        )

        try {
            composeRule.setContent {
                val baseContext = LocalContext.current
                val recCtx = recordingContext(baseContext, launched)
                CompositionLocalProvider(LocalContext provides recCtx) {
                    MyPhoneTheme(dynamicColor = false) {
                        RecentsScreen(
                            groupedCalls = com.myphone.dialer.TestCallLogGrouping.group(entries),
                            activeFilter = RecentsFilter.ALL,
                            onSelectFilter = {},
                            onCallNumber = { callClicks++ },
                            onMessageNumber = {},
                            onEditBeforeCall = {},
                            onCreateContact = {},
                            onBlockWithPattern = {},
                            onDeleteCallEntry = {},
                            defaultCountryIso = "US",
                        )
                    }
                }
            }

            composeRule.onNodeWithText("Alice").performClick()
            composeRule.onNodeWithTag("recent_action_meet_video_1").performScrollTo().performClick()

            composeRule.onNodeWithTag("video_call_chooser_dialog").assertDoesNotExist()
            assertEquals(1, launched.size)
            assertEquals(VideoCallIntegrationHelper.GOOGLE_MEET_PACKAGE, launched.single().`package`)
            assertEquals(VideoCallIntegrationHelper.ACTION_MEET_CALL, launched.single().action)
            assertEquals(0, callClicks)
            assertNoCellularCallLaunched(launched, app)
        } finally {
            shadowOf(app).denyPermissions(Manifest.permission.CALL_PHONE)
        }
    }

    @Test
    fun `RecentsScreen - only WhatsApp installed launches Data row for matched contact and wa me for unsaved or local-only contact`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val fakeProvider = FakeContactsDataProvider()
        val previousProvider = ShadowContentResolver.getProvider(ContactsContract.Data.CONTENT_URI)
        shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE)

        try {
            ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, fakeProvider)
            fakeProvider.rows += FakeDataRow(777L, 42L, VideoCallIntegrationHelper.MIME_WHATSAPP_VIDEO_CALL)
            fakeProvider.rows += FakeDataRow(888L, 99L, VideoCallIntegrationHelper.MIME_WHATSAPP_VIDEO_CALL)

            val dataRowIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(
                    Uri.parse("content://com.android.contacts/data/777"),
                    VideoCallIntegrationHelper.MIME_WHATSAPP_VIDEO_CALL,
                )
                setPackage(VideoCallIntegrationHelper.WHATSAPP_PACKAGE)
            }
            registerResolvableActivity(app, dataRowIntent, VideoCallIntegrationHelper.WHATSAPP_PACKAGE)
            registerWhatsAppWaMeHandler(app, "+919876543210")
            registerCarrierDialAndCallHandlers(app, "+919876543210")
            registerCarrierDialAndCallHandlers(app, "+919111111111")

            val contacts = listOf(
                PhoneContact(
                    id = 42L,
                    displayName = "Saved Priya",
                    phones = listOf(ContactPhone("09876543210", "Mobile")),
                    isLocalOnly = false,
                ),
                PhoneContact(
                    id = 99L,
                    displayName = "Local Only Contact",
                    phones = listOf(ContactPhone("+919111111111", "Mobile")),
                    isLocalOnly = true,
                ),
            )
            val now = System.currentTimeMillis()
            val entries = listOf(
                CallLogEntry(
                    id = 1L,
                    number = "+91 98765-43210",
                    cachedName = "Saved Priya",
                    type = CallDirectionType.INCOMING,
                    timestampMillis = now,
                ),
                CallLogEntry(
                    id = 2L,
                    number = "+919111111111",
                    cachedName = "Local Only Contact",
                    type = CallDirectionType.MISSED,
                    timestampMillis = now - 60_000L,
                ),
            )
            registerWhatsAppWaMeHandler(app, "+919111111111")

            val launched = mutableListOf<Intent>()
            var callClicks = 0
            composeRule.setContent {
                val baseContext = LocalContext.current
                val recCtx = recordingContext(baseContext, launched)
                CompositionLocalProvider(LocalContext provides recCtx) {
                    MyPhoneTheme(dynamicColor = false) {
                        RecentsScreen(
                            groupedCalls = com.myphone.dialer.TestCallLogGrouping.group(entries),
                            activeFilter = RecentsFilter.ALL,
                            onSelectFilter = {},
                            onCallNumber = { callClicks++ },
                            onMessageNumber = {},
                            onEditBeforeCall = {},
                            onCreateContact = {},
                            onBlockWithPattern = {},
                            onDeleteCallEntry = {},
                            contacts = contacts,
                            defaultCountryIso = "IN",
                        )
                    }
                }
            }

            // 1. Saved non-local contact -> launches ContactsContract Data row directly
            composeRule.onNodeWithText("Saved Priya").performClick()
            composeRule.onNodeWithTag("recent_action_meet_video_1").performScrollTo().performClick()
            composeRule.onNodeWithTag("video_call_chooser_dialog").assertDoesNotExist()
            assertEquals(1, launched.size)
            assertEquals(VideoCallIntegrationHelper.WHATSAPP_PACKAGE, launched.single().`package`)
            assertEquals("content://com.android.contacts/data/777", launched.single().data.toString())
            assertEquals(VideoCallIntegrationHelper.MIME_WHATSAPP_VIDEO_CALL, launched.single().type)
            assertNoCellularCallLaunched(launched, app)

            // 2. Local-only contact -> skips ContactsContract lookup and launches wa.me fallback
            launched.clear()
            composeRule.onNodeWithText("Local Only Contact").performClick()
            composeRule.onNodeWithTag("recent_action_meet_video_2").performScrollTo().performClick()
            composeRule.onNodeWithTag("video_call_chooser_dialog").assertDoesNotExist()
            assertEquals(1, launched.size)
            assertEquals(VideoCallIntegrationHelper.WHATSAPP_PACKAGE, launched.single().`package`)
            assertEquals("https://wa.me/919111111111", launched.single().data.toString())
            assertEquals(0, callClicks)
            assertNoCellularCallLaunched(launched, app)
        } finally {
            ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, previousProvider)
            shadowOf(app).denyPermissions(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE)
        }
    }

    @Test
    fun `RecentsScreen - neither Meet nor WhatsApp installed shows feedback and NEVER places a cellular call`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.CALL_PHONE)
        registerCarrierDialAndCallHandlers(app, "+14155550199")
        ShadowToast.reset()

        val launched = mutableListOf<Intent>()
        var callClicks = 0
        val entries = listOf(
            CallLogEntry(
                id = 1L,
                number = "+14155550199",
                cachedName = "Unknown Caller",
                type = CallDirectionType.MISSED,
                timestampMillis = System.currentTimeMillis(),
            )
        )

        try {
            composeRule.setContent {
                val baseContext = LocalContext.current
                val recCtx = recordingContext(baseContext, launched)
                CompositionLocalProvider(LocalContext provides recCtx) {
                    MyPhoneTheme(dynamicColor = false) {
                        RecentsScreen(
                            groupedCalls = com.myphone.dialer.TestCallLogGrouping.group(entries),
                            activeFilter = RecentsFilter.ALL,
                            onSelectFilter = {},
                            onCallNumber = { callClicks++ },
                            onMessageNumber = {},
                            onEditBeforeCall = {},
                            onCreateContact = {},
                            onBlockWithPattern = {},
                            onDeleteCallEntry = {},
                        )
                    }
                }
            }

            composeRule.onNodeWithText("Unknown Caller").performClick()
            composeRule.onNodeWithTag("recent_action_meet_video_1").performScrollTo().performClick()

            composeRule.onNodeWithTag("video_call_chooser_dialog").assertDoesNotExist()
            assertTrue("Must NEVER start any activity when no video apps installed", launched.isEmpty())
            assertEquals(0, callClicks)
            assertNoCellularCallLaunched(launched, app)
            assertEquals(
                VideoCallIntegrationHelper.VIDEO_UNAVAILABLE_MESSAGE,
                ShadowToast.getTextOfLatestToast(),
            )
        } finally {
            shadowOf(app).denyPermissions(Manifest.permission.CALL_PHONE)
            ShadowToast.reset()
        }
    }

    // -------------------------------------------------------------------------
    // ContactsScreen & ContactDetailSheet tests
    // -------------------------------------------------------------------------

    @Test
    fun `ContactsScreen and ContactDetailSheet - both Meet and WhatsApp installed opens video_call_chooser_dialog and launches picked app`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.CALL_PHONE)
        registerMeetCallHandler(app, "+919876543210")
        registerWhatsAppWaMeHandler(app, "+919876543210")
        registerCarrierDialAndCallHandlers(app, "+919876543210")

        val contact = PhoneContact(
            id = 42L,
            displayName = "Priya Sharma",
            phones = listOf(ContactPhone("09876543210", "Mobile")),
        )
        val launched = mutableListOf<Intent>()
        var callClicks = 0
        var selectedContact by mutableStateOf<PhoneContact?>(null)

        try {
            composeRule.setContent {
                val baseContext = LocalContext.current
                val recCtx = recordingContext(baseContext, launched)
                CompositionLocalProvider(LocalContext provides recCtx) {
                    MyPhoneTheme(dynamicColor = false) {
                        ContactsScreen(
                            contacts = listOf(contact),
                            sortOrder = ContactSortOrder.FIRST_NAME,
                            onCreateContact = {},
                            onOpenContactDetail = { selectedContact = it },
                            onCallNumber = { callClicks++ },
                            defaultCountryIso = "IN",
                        )
                        selectedContact?.let { detailContact ->
                            ContactDetailSheet(
                                contact = detailContact,
                                recentCalls = emptyList(),
                                isBlocked = false,
                                onDismiss = { selectedContact = null },
                                onToggleFavorite = {},
                                onCallNumber = { callClicks++ },
                                onMessageNumber = {},
                                onEdit = {},
                                onBlockOrUnblock = {},
                                onDelete = {},
                                defaultCountryIso = "IN",
                            )
                        }
                    }
                }
            }

            composeRule.onNodeWithText("Priya Sharma").performClick()
            composeRule.onNodeWithTag("contact_action_whatsapp_call").performScrollTo().assertIsDisplayed()

            withShortDialogIdleTimeout {
                composeRule.onNodeWithTag("contact_action_meet_video").performScrollTo().assertIsDisplayed().performClick()
                assertTrue(launched.isEmpty())
                composeRule.onNodeWithTag("video_call_chooser_dialog").assertIsDisplayed()
                composeRule.onNodeWithTag("video_call_option_meet").assertIsDisplayed()
                composeRule.onNodeWithTag("video_call_option_whatsapp").assertIsDisplayed()
                assertNoEmojisInSemanticsTree()

                composeRule.onNodeWithTag("video_call_option_meet").performClick()
            }
            composeRule.onNodeWithTag("video_call_chooser_dialog").assertDoesNotExist()
            assertEquals(VideoCallIntegrationHelper.GOOGLE_MEET_PACKAGE, launched.single().`package`)
            assertEquals(Uri.parse("tel:+919876543210"), launched.single().data)
            assertNoCellularCallLaunched(launched, app)

            launched.clear()
            withShortDialogIdleTimeout {
                composeRule.onNodeWithTag("contact_action_meet_video").performScrollTo().performClick()
                composeRule.onNodeWithTag("video_call_option_whatsapp").performClick()
            }
            assertEquals(VideoCallIntegrationHelper.WHATSAPP_PACKAGE, launched.single().`package`)
            assertEquals(Uri.parse("https://wa.me/919876543210"), launched.single().data)
            assertEquals(0, callClicks)
            assertNoCellularCallLaunched(launched, app)
        } finally {
            shadowOf(app).denyPermissions(Manifest.permission.CALL_PHONE)
        }
    }

    @Test
    fun `ContactDetailSheet - Meet only, WhatsApp only (Data row and wa me fallback), and neither installed behave safely`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val fakeProvider = FakeContactsDataProvider()
        val previousProvider = ShadowContentResolver.getProvider(ContactsContract.Data.CONTENT_URI)

        try {
            ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, fakeProvider)
            shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE)
            registerCarrierDialAndCallHandlers(app, "+14155550144")
            registerCarrierDialAndCallHandlers(app, "+14155550155")
            registerCarrierDialAndCallHandlers(app, "+14155550166")

            // Register distinct numbers for each sub-scenario to keep PackageManager isolated
            registerMeetCallHandler(app, "+14155550144")

            fakeProvider.rows += FakeDataRow(555L, 88L, VideoCallIntegrationHelper.MIME_WHATSAPP_VIDEO_CALL)
            val waDataIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(
                    Uri.parse("content://com.android.contacts/data/555"),
                    VideoCallIntegrationHelper.MIME_WHATSAPP_VIDEO_CALL,
                )
                setPackage(VideoCallIntegrationHelper.WHATSAPP_PACKAGE)
            }
            registerResolvableActivity(app, waDataIntent, VideoCallIntegrationHelper.WHATSAPP_PACKAGE)
            registerWhatsAppWaMeHandler(app, "+14155550155")

            var activeContact by mutableStateOf(
                PhoneContact(
                    id = 87L,
                    displayName = "Meet Only",
                    phones = listOf(ContactPhone("+14155550144", "Mobile")),
                )
            )
            val launched = mutableListOf<Intent>()
            var callClicks = 0

            composeRule.setContent {
                val baseContext = LocalContext.current
                val recCtx = recordingContext(baseContext, launched)
                CompositionLocalProvider(LocalContext provides recCtx) {
                    MyPhoneTheme(dynamicColor = false) {
                        ContactDetailSheet(
                            contact = activeContact,
                            recentCalls = emptyList(),
                            isBlocked = false,
                            onDismiss = {},
                            onToggleFavorite = {},
                            onCallNumber = { callClicks++ },
                            onMessageNumber = {},
                            onEdit = {},
                            onBlockOrUnblock = {},
                            onDelete = {},
                        )
                    }
                }
            }

            // 1. Meet only -> launches Meet directly
            composeRule.onNodeWithTag("contact_action_meet_video").performScrollTo().performClick()
            composeRule.onNodeWithTag("video_call_chooser_dialog").assertDoesNotExist()
            assertEquals(VideoCallIntegrationHelper.GOOGLE_MEET_PACKAGE, launched.single().`package`)
            assertEquals(VideoCallIntegrationHelper.ACTION_MEET_CALL, launched.single().action)
            assertNoCellularCallLaunched(launched, app)

            // 2. WhatsApp only with Data row
            launched.clear()
            activeContact = PhoneContact(
                id = 88L,
                displayName = "WhatsApp Data Contact",
                phones = listOf(ContactPhone("+14155550155", "Mobile")),
                isLocalOnly = false,
            )
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("contact_action_meet_video").performScrollTo().performClick()
            composeRule.onNodeWithTag("video_call_chooser_dialog").assertDoesNotExist()
            assertEquals(VideoCallIntegrationHelper.WHATSAPP_PACKAGE, launched.single().`package`)
            assertEquals("content://com.android.contacts/data/555", launched.single().data.toString())
            assertEquals(VideoCallIntegrationHelper.MIME_WHATSAPP_VIDEO_CALL, launched.single().type)
            assertNoCellularCallLaunched(launched, app)

            // 3. WhatsApp only with isLocalOnly = true -> wa.me fallback
            launched.clear()
            activeContact = PhoneContact(
                id = 88L,
                displayName = "WhatsApp Local Contact",
                phones = listOf(ContactPhone("+14155550155", "Mobile")),
                isLocalOnly = true,
            )
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("contact_action_meet_video").performScrollTo().performClick()
            composeRule.onNodeWithTag("video_call_chooser_dialog").assertDoesNotExist()
            assertEquals(VideoCallIntegrationHelper.WHATSAPP_PACKAGE, launched.single().`package`)
            assertEquals("https://wa.me/14155550155", launched.single().data.toString())
            assertNoCellularCallLaunched(launched, app)

            // 4. Neither installed -> helpful toast feedback & zero cellular calls
            launched.clear()
            ShadowToast.reset()
            activeContact = PhoneContact(
                id = 89L,
                displayName = "No Video Apps",
                phones = listOf(ContactPhone("+14155550166", "Mobile")),
            )
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("contact_action_meet_video").performScrollTo().performClick()
            composeRule.onNodeWithTag("video_call_chooser_dialog").assertDoesNotExist()
            assertTrue(launched.isEmpty())
            assertEquals(0, callClicks)
            assertEquals(
                VideoCallIntegrationHelper.VIDEO_UNAVAILABLE_MESSAGE,
                ShadowToast.getTextOfLatestToast(),
            )
            assertNoCellularCallLaunched(launched, app)
        } finally {
            ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, previousProvider)
            shadowOf(app).denyPermissions(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE)
            ShadowToast.reset()
        }
    }

    // -------------------------------------------------------------------------
    // InCallScreen tests
    // -------------------------------------------------------------------------

    @Test
    fun `InCallScreen - covers chooser with light surface in dark theme, Meet only, WhatsApp only, neither installed, and pure white background`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val fakeProvider = FakeContactsDataProvider()
        val previousProvider = ShadowContentResolver.getProvider(ContactsContract.Data.CONTENT_URI)
        val prevInspector = isDebugInspectorInfoEnabled
        isDebugInspectorInfoEnabled = true

        try {
            ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, fakeProvider)
            shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE)

            // Distinct numbers per scenario on InCallScreen
            // +14155550301 -> Both Meet & WhatsApp
            registerMeetCallHandler(app, "+14155550301")
            registerWhatsAppWaMeHandler(app, "+14155550301")
            // +14155550302 -> Meet only
            registerMeetCallHandler(app, "+14155550302")
            // +14155550303 -> WhatsApp only (Data row for contactId 55L; wa.me for contactId null)
            fakeProvider.rows += FakeDataRow(901L, 55L, VideoCallIntegrationHelper.MIME_WHATSAPP_VIDEO_CALL)
            val waDataIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(
                    Uri.parse("content://com.android.contacts/data/901"),
                    VideoCallIntegrationHelper.MIME_WHATSAPP_VIDEO_CALL,
                )
                setPackage(VideoCallIntegrationHelper.WHATSAPP_PACKAGE)
            }
            registerResolvableActivity(app, waDataIntent, VideoCallIntegrationHelper.WHATSAPP_PACKAGE)
            registerWhatsAppWaMeHandler(app, "+14155550303")
            // +14155550304 -> Neither installed (only carrier handlers)
            registerCarrierDialAndCallHandlers(app, "+14155550301")
            registerCarrierDialAndCallHandlers(app, "+14155550304")

            var callState by mutableStateOf(Call.STATE_RINGING)
            var activeNumber by mutableStateOf("+14155550301")
            var activeContactId by mutableStateOf<Long?>(null)
            var hostView: View? = null
            val launched = mutableListOf<Intent>()

            composeRule.setContent {
                hostView = LocalView.current
                val baseContext = LocalContext.current
                val recCtx = recordingContext(baseContext, launched)
                CompositionLocalProvider(LocalContext provides recCtx) {
                    MyPhoneTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                        InCallScreen(
                            state = InCallUiState(
                                primaryCall = ManagedCallUi(
                                    id = "incall-vc-1",
                                    number = activeNumber,
                                    displayName = "Priya Sharma",
                                    state = callState,
                                    connectTimeMillis = if (callState == Call.STATE_ACTIVE) {
                                        System.currentTimeMillis() - 5_000L
                                    } else {
                                        0L
                                    },
                                    isHoldable = true,
                                    isConference = false,
                                    verificationStatus = 0,
                                ),
                            ),
                            quickResponses = emptyList(),
                            onAnswer = {},
                            onDecline = {},
                            onHangUp = {},
                            onToggleMute = {},
                            onSelectAudioRoute = {},
                            onToggleHold = {},
                            onSwapCalls = {},
                            onMergeCalls = {},
                            onAddCall = {},
                            onPlayDtmf = {},
                            defaultCountryIso = "US",
                            contactId = activeContactId,
                        )
                    }
                }
            }

            // Ringing -> pure white root, force-dark disabled, video button hidden
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                assertFalse(hostView!!.isForceDarkAllowed)
            }
            assertTrue(
                "InCallScreen root must preserve Color.White under ThemeMode.DARK",
                Color.White in ancestorBackgroundColors(composeRule.onNodeWithTag("incall_caller_title")),
            )
            composeRule.onNodeWithTag("incall_action_meet_video").assertDoesNotExist()

            // Active -> pure white root preserved, video button visible
            callState = Call.STATE_ACTIVE
            composeRule.waitForIdle()
            assertTrue(
                "InCallScreen active root must preserve Color.White under ThemeMode.DARK",
                Color.White in ancestorBackgroundColors(composeRule.onNodeWithTag("incall_caller_title")),
            )

            // (a) Both Meet & WhatsApp installed -> chooser opens with light Color.White surface under DARK theme
            withShortDialogIdleTimeout {
                composeRule.onNodeWithTag("incall_action_meet_video").assertIsDisplayed().performClick()
                composeRule.onNodeWithTag("video_call_chooser_dialog").assertIsDisplayed()
                val dialogBg = ancestorBackgroundColors(composeRule.onNodeWithTag("video_call_chooser_dialog"))
                assertTrue(
                    "InCallScreen VideoCallChooserDialog must stay light-surface Color.White under ThemeMode.DARK, got $dialogBg",
                    Color.White in dialogBg,
                )
                assertNoEmojisInSemanticsTree()

                composeRule.onNodeWithTag("video_call_option_meet").performClick()
            }
            assertEquals(VideoCallIntegrationHelper.GOOGLE_MEET_PACKAGE, launched.single().`package`)
            assertEquals(VideoCallIntegrationHelper.ACTION_MEET_CALL, launched.single().action)
            assertNoCellularCallLaunched(launched, app)

            launched.clear()
            withShortDialogIdleTimeout {
                composeRule.onNodeWithTag("incall_action_meet_video").performClick()
                composeRule.onNodeWithTag("video_call_option_whatsapp").performClick()
            }
            assertEquals(VideoCallIntegrationHelper.WHATSAPP_PACKAGE, launched.single().`package`)
            assertEquals("https://wa.me/14155550301", launched.single().data.toString())
            assertNoCellularCallLaunched(launched, app)

            // (b) Only Meet installed -> launches Meet directly
            launched.clear()
            activeNumber = "+14155550302"
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("incall_action_meet_video").performClick()
            composeRule.onNodeWithTag("video_call_chooser_dialog").assertDoesNotExist()
            assertEquals(VideoCallIntegrationHelper.GOOGLE_MEET_PACKAGE, launched.single().`package`)
            assertNoCellularCallLaunched(launched, app)

            // (c1) Only WhatsApp installed with ContactsContract Data row
            launched.clear()
            activeNumber = "+14155550303"
            activeContactId = 55L
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("incall_action_meet_video").performClick()
            composeRule.onNodeWithTag("video_call_chooser_dialog").assertDoesNotExist()
            assertEquals(VideoCallIntegrationHelper.WHATSAPP_PACKAGE, launched.single().`package`)
            assertEquals("content://com.android.contacts/data/901", launched.single().data.toString())
            assertEquals(VideoCallIntegrationHelper.MIME_WHATSAPP_VIDEO_CALL, launched.single().type)
            assertNoCellularCallLaunched(launched, app)

            // (c2) Only WhatsApp installed without contactId -> wa.me fallback
            launched.clear()
            activeContactId = null
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("incall_action_meet_video").performClick()
            composeRule.onNodeWithTag("video_call_chooser_dialog").assertDoesNotExist()
            assertEquals(VideoCallIntegrationHelper.WHATSAPP_PACKAGE, launched.single().`package`)
            assertEquals("https://wa.me/14155550303", launched.single().data.toString())
            assertNoCellularCallLaunched(launched, app)

            // (d) Neither installed -> shows feedback toast and never places cellular call
            launched.clear()
            ShadowToast.reset()
            activeNumber = "+14155550304"
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("incall_action_meet_video").performClick()
            composeRule.onNodeWithTag("video_call_chooser_dialog").assertDoesNotExist()
            assertTrue(launched.isEmpty())
            assertEquals(
                VideoCallIntegrationHelper.VIDEO_UNAVAILABLE_MESSAGE,
                ShadowToast.getTextOfLatestToast(),
            )
            assertNoCellularCallLaunched(launched, app)
        } finally {
            isDebugInspectorInfoEnabled = prevInspector
            ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, previousProvider)
            shadowOf(app).denyPermissions(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE)
            ShadowToast.reset()
        }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h640dp-xhdpi")
    fun `InCallScreen - compact 360x640 VideoCallChooserDialog renders all 3 providers, clipboard hint, and cancel cleanly`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val clipboard = app.getSystemService(ClipboardManager::class.java)
        registerInstalledLauncherApp(app, VideoCallIntegrationHelper.GOOGLE_MEET_PACKAGE)
        registerWhatsAppWaMeHandler(app, "+14155550400", VideoCallIntegrationHelper.WHATSAPP_PACKAGE)
        registerWhatsAppWaMeHandler(app, "+14155550400", VideoCallIntegrationHelper.WHATSAPP_BUSINESS_PACKAGE)

        val launched = mutableListOf<Intent>()
        composeRule.setContent {
            val baseContext = LocalContext.current
            val recCtx = recordingContext(baseContext, launched)
            CompositionLocalProvider(LocalContext provides recCtx) {
                MyPhoneTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                    InCallScreen(
                        state = InCallUiState(
                            primaryCall = ManagedCallUi(
                                id = "compact-vc",
                                number = "+14155550400",
                                displayName = "Alex Mercer",
                                state = Call.STATE_ACTIVE,
                                connectTimeMillis = System.currentTimeMillis() - 5_000L,
                                isHoldable = true,
                                isConference = false,
                                verificationStatus = 0,
                            ),
                        ),
                        quickResponses = emptyList(),
                        onAnswer = {},
                        onDecline = {},
                        onHangUp = {},
                        onToggleMute = {},
                        onSelectAudioRoute = {},
                        onToggleHold = {},
                        onSwapCalls = {},
                        onMergeCalls = {},
                        onAddCall = {},
                        onPlayDtmf = {},
                    )
                }
            }
        }

        withShortDialogIdleTimeout {
            composeRule.onNodeWithTag("incall_action_meet_video").assertIsDisplayed().performClick()
            composeRule.onNodeWithTag("video_call_chooser_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("video_call_option_meet").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithText("Copy number and open Google Meet").assertIsDisplayed()
            composeRule.onNodeWithTag("video_call_option_whatsapp").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("video_call_option_whatsapp_business").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("video_call_chooser_cancel").assertIsDisplayed()
            assertNoEmojisInSemanticsTree()

            composeRule.onNodeWithTag("video_call_option_whatsapp_business").performScrollTo().performClick()
        }
        assertEquals(VideoCallIntegrationHelper.WHATSAPP_BUSINESS_PACKAGE, launched.single().`package`)
        assertEquals("https://wa.me/14155550400", launched.single().data.toString())
        assertNoCellularCallLaunched(launched, app)
        assertNotNull(clipboard)
    }

    // -------------------------------------------------------------------------
    // MainPhoneScreen end-to-end integration test
    // -------------------------------------------------------------------------

    @Test
    fun `MainPhoneScreen - Recents tab and Contacts detail sheet open chooser and launch video app with zero cellular fallback`() {
        val app = ApplicationProvider.getApplicationContext<MyPhoneApplication>()
        registerMeetCallHandler(app, "+919876543210")
        registerWhatsAppWaMeHandler(app, "+919876543210")
        registerCarrierDialAndCallHandlers(app, "+919876543210")

        app.container.contactsRepository.saveContact("Priya Sharma", "+919876543210")
        app.container.callLogRepository.recordCompletedCall(
            number = "+919876543210",
            type = CallDirectionType.INCOMING,
            durationSeconds = 45L,
        )
        val vm = MainViewModel(app)
        var hostContext: Context? = null

        try {
            composeRule.setContent {
                hostContext = LocalContext.current
                MyPhoneTheme(dynamicColor = false) {
                    MainPhoneScreen(
                        viewModel = vm,
                        onRequestDefaultDialer = {},
                        onRequestCallScreeningRole = {},
                    )
                }
            }

            // Drain any unrelated startup intents
            while (shadowOf(app).nextStartedActivity != null) { /* drain */ }
            (hostContext as? Activity)?.let { act ->
                while (shadowOf(act).nextStartedActivity != null) { /* drain */ }
            }

            // 1. Recents tab -> expand entry -> Meet Video -> chooser -> pick WhatsApp
            composeRule.onNodeWithText("Recents").performClick()
            composeRule.waitUntil(timeoutMillis = 3_000L) {
                vm.callLogsFlow.value.any { it.number == "+919876543210" }
            }
            val entryId = vm.callLogsFlow.value.first { it.number == "+919876543210" }.id
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Priya Sharma").performClick()

            withShortDialogIdleTimeout {
                composeRule.onNodeWithTag("recent_action_meet_video_$entryId").performScrollTo().performClick()
                composeRule.onNodeWithTag("video_call_chooser_dialog").assertIsDisplayed()
                composeRule.onNodeWithTag("video_call_option_whatsapp").performClick()
            }
            val recentStarted = (hostContext as? Activity)?.let { shadowOf(it).nextStartedActivity }
                ?: shadowOf(app).nextStartedActivity
            assertNotNull("Expected WhatsApp launch from MainPhoneScreen Recents tab", recentStarted)
            assertEquals(VideoCallIntegrationHelper.WHATSAPP_PACKAGE, recentStarted!!.`package`)
            assertEquals("https://wa.me/919876543210", recentStarted.data.toString())
            assertNoCellularCallLaunched(listOf(recentStarted), app)

            // 2. Contacts tab -> open Priya Sharma -> Meet Video -> chooser -> pick Google Meet
            composeRule.onNodeWithContentDescription("Contacts", useUnmergedTree = true).performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Priya Sharma").performClick()

            withShortDialogIdleTimeout {
                composeRule.onNodeWithTag("contact_action_meet_video").performScrollTo().performClick()
                composeRule.onNodeWithTag("video_call_chooser_dialog").assertIsDisplayed()
                composeRule.onNodeWithTag("video_call_option_meet").performClick()
            }
            val contactStarted = (hostContext as? Activity)?.let { shadowOf(it).nextStartedActivity }
                ?: shadowOf(app).nextStartedActivity
            assertNotNull("Expected Google Meet launch from MainPhoneScreen ContactDetailSheet", contactStarted)
            assertEquals(VideoCallIntegrationHelper.GOOGLE_MEET_PACKAGE, contactStarted!!.`package`)
            assertEquals(VideoCallIntegrationHelper.ACTION_MEET_CALL, contactStarted.action)
            assertNoCellularCallLaunched(listOf(contactStarted), app)
        } finally {
            app.container.callLogRepository.clearAll()
            app.container.contactsRepository.contactsFlow.value
                .filter { it.isLocalOnly && it.displayName == "Priya Sharma" }
                .forEach { app.container.contactsRepository.deleteContact(it) }
            ShadowToast.reset()
        }
    }

    private fun ancestorBackgroundColors(nodeInteraction: SemanticsNodeInteraction): List<Color> {
        val colors = mutableListOf<Color>()
        var current: LayoutInfo? = nodeInteraction.fetchSemanticsNode().layoutInfo
        while (current != null) {
            current.getModifierInfo()
                .mapNotNull { it.modifier as? InspectableValue }
                .filter { it.nameFallback == "background" }
                .forEach { bgModifier ->
                    val props = bgModifier.inspectableElements.associate { it.name to it.value }
                    (props["color"] as? Color)?.let { colors += it }
                    (props["brush"] as? SolidColor)?.let { colors += it.value }
                }
            current = current.parentInfo
        }
        return colors
    }

    private inline fun withShortDialogIdleTimeout(
        seconds: Long = 10L,
        block: () -> Unit,
    ) {
        val setTimeout = Class.forName("androidx.test.espresso.IdlingPolicies").getMethod(
            "setMasterPolicyTimeout",
            Long::class.javaPrimitiveType,
            TimeUnit::class.java,
        )
        setTimeout.invoke(null, seconds, TimeUnit.SECONDS)
        try {
            block()
        } finally {
            setTimeout.invoke(null, 60L, TimeUnit.SECONDS)
        }
    }

    private fun assertNoEmojisInSemanticsTree() {
        val roots = composeRule.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes()
        val dialogRoots = runCatching {
            composeRule.onAllNodes(isDialog(), useUnmergedTree = true).fetchSemanticsNodes()
        }.getOrDefault(emptyList())
        (roots + dialogRoots).forEach { root ->
            checkNodeForEmojis(root)
        }
    }

    private fun checkNodeForEmojis(node: SemanticsNode) {
        val texts = node.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()
        val editable = node.config.getOrNull(SemanticsProperties.EditableText)?.text
        val descriptions = node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        (texts + listOfNotNull(editable) + descriptions).forEach { value ->
            assertFalse("UI semantics text/description must not contain emojis: '$value'", containsEmoji(value))
        }
        node.children.forEach { checkNodeForEmojis(it) }
    }

    private fun containsEmoji(text: String): Boolean {
        var i = 0
        while (i < text.length) {
            val cp = Character.codePointAt(text, i)
            if (cp in 0x1F300..0x1FAFF || cp in 0x2600..0x27BF || cp == 0xFE0F) {
                return true
            }
            i += Character.charCount(cp)
        }
        return false
    }
}
