package com.myphone.dialer.ui

import android.Manifest
import android.content.ClipboardManager
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Build
import android.provider.CalendarContract
import android.telecom.Call
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.LayoutInfo
import androidx.compose.ui.platform.InspectableValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.isDebugInspectorInfoEnabled
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.BuildConfig
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.data.AddRuleResult
import com.myphone.dialer.data.AppSettings
import com.myphone.dialer.data.CallNote
import com.myphone.dialer.data.ContactPhone
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.data.ThemeMode
import com.myphone.dialer.data.VoicemailItem
import com.myphone.dialer.domain.blocking.BlockDecision
import com.myphone.dialer.domain.blocking.BlockRule
import com.myphone.dialer.domain.blocking.RuleKind
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.domain.calllog.CallLogGrouper
import com.myphone.dialer.domain.calllog.RecentsFilter
import com.myphone.dialer.domain.spam.SpamCategory
import com.myphone.dialer.domain.spam.SpamVerdict
import com.myphone.dialer.domain.telecom.DirectChatPlatform
import com.myphone.dialer.domain.telecom.ParsedBusinessCard
import com.myphone.dialer.telecom.CallManager
import com.myphone.dialer.telecom.CompletedCallFollowUp
import com.myphone.dialer.telecom.InCallUiState
import com.myphone.dialer.telecom.ManagedCallUi
import com.myphone.dialer.ui.blocking.BlockedNumbersScreen
import com.myphone.dialer.ui.components.CallbackReminderDialog
import com.myphone.dialer.ui.components.DirectChatChooserDialog
import com.myphone.dialer.ui.components.PhoneDisplayFormatter
import com.myphone.dialer.ui.components.SharedContactImportDialog
import com.myphone.dialer.ui.dialpad.DialpadSheet
import com.myphone.dialer.ui.incall.InCallScreen
import com.myphone.dialer.ui.tabs.ContactDetailSheet
import com.myphone.dialer.ui.tabs.CreateEditContactDialog
import com.myphone.dialer.ui.tabs.RecentsScreen
import com.myphone.dialer.ui.tabs.VoicemailScreen
import com.myphone.dialer.ui.theme.MyPhoneTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
class WhatsAppGeminiClockLensUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private class FakeUiCalendarProvider : ContentProvider() {
        val events = CopyOnWriteArrayList<ContentValues>()

        override fun onCreate(): Boolean = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor {
            if (uri.toString().startsWith(CalendarContract.Instances.CONTENT_URI.toString())) {
                val cols = projection ?: arrayOf(
                    CalendarContract.Instances.EVENT_ID,
                    CalendarContract.Instances.TITLE,
                    CalendarContract.Instances.BEGIN,
                    CalendarContract.Instances.END,
                    CalendarContract.Instances.AVAILABILITY,
                    CalendarContract.Instances.EVENT_LOCATION,
                    CalendarContract.Instances.DESCRIPTION,
                    CalendarContract.Instances.ALL_DAY,
                )
                val cursor = MatrixCursor(cols)
                events.forEach { row ->
                    cursor.addRow(cols.map { col -> row.get(col) }.toTypedArray())
                }
                return cursor
            }
            return MatrixCursor(projection ?: emptyArray())
        }

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    }

    @Test
    fun `Suite 1 InCallScreen Quick-Decline WhatsApp toggle defaults off, declines via WhatsApp when on, and stays pure white`() {
        var declinedSms: String? = "UNSET"
        var declinedWhatsApp: String? = null
        var useCallback by mutableStateOf(true)
        var hostView: View? = null

        val prevInspector = isDebugInspectorInfoEnabled
        isDebugInspectorInfoEnabled = true
        try {
            composeRule.setContent {
                hostView = LocalView.current
                MyPhoneTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                    InCallScreen(
                        state = InCallUiState(
                            primaryCall = ManagedCallUi(
                                id = "wa-ring-1",
                                number = "+14155550101",
                                displayName = "Priya Sharma",
                                state = Call.STATE_RINGING,
                                connectTimeMillis = 0L,
                                isHoldable = false,
                                isConference = false,
                                verificationStatus = 0,
                            ),
                            busyDeclineMessage = "In a meeting until 4:00 PM — I'll call you right back.",
                        ),
                        quickResponses = listOf("Can't talk now."),
                        onAnswer = {},
                        onDecline = { declinedSms = it },
                        onHangUp = {},
                        onToggleMute = {},
                        onSelectAudioRoute = {},
                        onToggleHold = {},
                        onSwapCalls = {},
                        onMergeCalls = {},
                        onAddCall = {},
                        onPlayDtmf = {},
                        onDeclineViaWhatsApp = if (useCallback) { msg -> declinedWhatsApp = msg } else null,
                    )
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                assertFalse(hostView!!.isForceDarkAllowed)
            }
            val rootColors = ancestorBackgroundColors(composeRule.onNodeWithTag("incall_caller_title"))
            assertTrue("Expected Color.White root background, got $rootColors", Color.White in rootColors)

            withShortDialogIdleTimeout {
                // Default switch is OFF -> standard SMS decline callback receives message
                composeRule.onNodeWithTag("incall_quick_reply_button").performClick()
                composeRule.onNodeWithTag("incall_decline_via_whatsapp_switch").assertIsOff()
                val dialogBg = ancestorBackgroundColors(
                    composeRule.onNode(hasText("Decline with message") and hasAnyAncestor(isDialog()), useUnmergedTree = true)
                )
                assertTrue("Quick-decline dialog must keep pure Color.White, got $dialogBg", Color.White in dialogBg)
                assertNoEmojisInSemanticsTree()

                composeRule.onNodeWithText("Can't talk now.").performClick()
                assertEquals("Can't talk now.", declinedSms)
                assertNull(declinedWhatsApp)

                // Toggle switch ON -> busy decline dispatches via WhatsApp without carrier SMS body
                composeRule.onNodeWithTag("incall_quick_reply_button").performClick()
                composeRule.onNodeWithTag("incall_decline_via_whatsapp_switch").performClick().assertIsOn()
                composeRule.onNodeWithTag("incall_busy_decline_option").performClick()
                assertEquals(
                    "In a meeting until 4:00 PM — I'll call you right back.",
                    declinedWhatsApp,
                )

                // Fallback path when onDeclineViaWhatsApp == null -> calls onDecline(null) and launches WhatsApp/SMS safely
                useCallback = false
                declinedSms = "UNSET"
                composeRule.waitForIdle()
                composeRule.onNodeWithTag("incall_quick_reply_button").performClick()
                composeRule.onNodeWithTag("incall_decline_via_whatsapp_switch").performClick().assertIsOn()
                composeRule.onNodeWithText("Can't talk now.").performClick()
                assertNull(declinedSms)
            }
        } finally {
            isDebugInspectorInfoEnabled = prevInspector
        }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h640dp-xhdpi")
    fun `Suite 1 InCallScreen Quick-Decline dialog with WhatsApp switch fits cleanly on compact 360x640 viewport`() {
        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                InCallScreen(
                    state = InCallUiState(
                        primaryCall = ManagedCallUi(
                            id = "wa-compact-1",
                            number = "+14155550101",
                            displayName = "Priya Sharma",
                            state = Call.STATE_RINGING,
                            connectTimeMillis = 0L,
                            isHoldable = false,
                            isConference = false,
                            verificationStatus = 0,
                        ),
                        busyDeclineMessage = "In a meeting until 4:00 PM — I'll call you right back.",
                    ),
                    quickResponses = listOf("Can't talk now."),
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

        withShortDialogIdleTimeout {
            composeRule.onNodeWithTag("incall_quick_reply_button").performClick()
            composeRule.onNodeWithTag("incall_decline_via_whatsapp_switch").assertIsDisplayed().assertIsOff()
            composeRule.onNodeWithTag("incall_busy_decline_option").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithText("Cancel").assertIsDisplayed()
            assertNoEmojisInSemanticsTree()
        }
    }

    @Test
    fun `Suite 1 DirectChatChooserDialog surfaces conditional template chips and passes pre-filled messages`() {
        var latestNote by mutableStateOf("Send Q4 contract")
        var address by mutableStateOf("100 MG Road, Bengaluru")
        var selectedWithMsg: Triple<DirectChatPlatform, String, String>? = null

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                DirectChatChooserDialog(
                    rawNumber = "+919876543210",
                    defaultCountryIso = "IN",
                    onDismiss = {},
                    onSelectPlatform = { _, _ -> },
                    latestNote = latestNote,
                    contactAddress = address,
                    onSelectPlatformWithMessage = { platform, number, message ->
                        selectedWithMsg = Triple(platform, number, message)
                    },
                )
            }
        }

        withShortDialogIdleTimeout {
            composeRule.onNodeWithTag("direct_chat_template_call_back").assertIsDisplayed()
            composeRule.onNodeWithTag("direct_chat_template_note").assertIsDisplayed()
            composeRule.onNodeWithTag("direct_chat_template_address").assertIsDisplayed()
            assertNoEmojisInSemanticsTree()

            composeRule.onNodeWithTag("direct_chat_template_call_back").performClick()
            composeRule.onNodeWithTag("direct_chat_message_input")
                .assertTextContains("Tried calling you just now", substring = true)
            composeRule.onNodeWithTag(DirectChatPlatform.WHATSAPP.testTag).performScrollTo().performClick()
            assertEquals(DirectChatPlatform.WHATSAPP, selectedWithMsg?.first)
            assertEquals("Tried calling you just now — please call back when free.", selectedWithMsg?.third)

            composeRule.onNodeWithTag("direct_chat_template_note").performClick()
            composeRule.onNodeWithTag(DirectChatPlatform.SMS.testTag).performScrollTo().performClick()
            assertEquals(DirectChatPlatform.SMS, selectedWithMsg?.first)
            assertEquals("Send Q4 contract", selectedWithMsg?.third)

            composeRule.onNodeWithTag("direct_chat_template_address").performClick()
            composeRule.onNodeWithTag("direct_chat_message_input")
                .assertTextContains("Address: 100 MG Road, Bengaluru", substring = true)

            latestNote = ""
            address = ""
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("direct_chat_template_note").assertDoesNotExist()
            composeRule.onNodeWithTag("direct_chat_template_address").assertDoesNotExist()
        }
    }

    @Test
    fun `Suites 1, 2, 3 ContactDetailSheet surfaces WhatsApp Call, Share vCard, Gemini Draft and Prep, and TimeZone Guard conditionally`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        val tokyoLateMillis = Instant.parse("2026-12-04T14:30:00Z").toEpochMilli() // 23:30 JST (off-hours)
        val foreignContact = PhoneContact(
            id = 88L,
            displayName = "Kenji Sato",
            phones = listOf(ContactPhone("+81312345678", "Work")),
            email = "kenji@tokyo.example",
            notes = "Prefers morning briefings",
        )
        val domesticContact = PhoneContact(
            id = 89L,
            displayName = "No Phone Contact",
            phones = emptyList(),
        )

        var activeContact by mutableStateOf(foreignContact)
        var whatsappClicked = false
        var vcardClicked = false
        var geminiDraftClicked = false
        var alarmResult: Triple<Int, Int, String>? = null

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                ContactDetailSheet(
                    contact = activeContact,
                    recentCalls = emptyList(),
                    isBlocked = false,
                    onDismiss = {},
                    onToggleFavorite = {},
                    onCallNumber = {},
                    onMessageNumber = {},
                    onEdit = {},
                    onBlockOrUnblock = {},
                    onDelete = {},
                    contactCallNotes = listOf(
                        CallNote(
                            id = 1L,
                            phoneNumber = "+81312345678",
                            noteText = "Confirm API contract",
                            callTimestampMillis = tokyoLateMillis - 3_600_000L,
                            updatedAtMillis = tokyoLateMillis - 3_600_000L,
                        )
                    ),
                    defaultCountryIso = "US",
                    nowMillisProvider = { tokyoLateMillis },
                    userZoneId = ZoneId.of("America/New_York"),
                    upcomingMeetingTitle = "Tokyo Partnership Sync",
                    onWhatsAppCall = { whatsappClicked = true },
                    onShareVCard = { vcardClicked = true },
                    onGeminiDraftFollowUp = { geminiDraftClicked = true },
                    onGeminiPrepCall = null, // Verify real GeminiPromptHelper clipboard handoff with meeting title
                    onSetMorningAlarm = { h, m, label -> alarmResult = Triple(h, m, label) },
                )
            }
        }

        composeRule.onNodeWithTag("contact_timezone_guard_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("timezone_set_morning_alarm_button").performScrollTo().performClick()
        val capturedAlarm = checkNotNull(alarmResult)
        assertEquals(19, capturedAlarm.first)
        assertEquals(0, capturedAlarm.second)
        assertTrue(capturedAlarm.third.contains("Kenji Sato"))

        composeRule.onNodeWithTag("contact_action_whatsapp_call").performScrollTo().assertIsDisplayed().performClick()
        assertTrue(whatsappClicked)

        composeRule.onNodeWithTag("contact_action_share_vcard").performScrollTo().assertIsDisplayed().performClick()
        assertTrue(vcardClicked)

        composeRule.onNodeWithTag("contact_action_gemini_summary").performScrollTo().assertIsDisplayed().performClick()
        assertTrue(geminiDraftClicked)

        composeRule.onNodeWithTag("contact_action_gemini_prep").performScrollTo().assertIsDisplayed().performClick()
        val copiedPrep = clipboard.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
        assertTrue(copiedPrep.contains("Kenji Sato"))
        assertTrue(copiedPrep.contains("Tokyo Partnership Sync"))
        assertTrue(copiedPrep.contains("Confirm API contract"))
        assertNoEmojisInSemanticsTree()

        // Switching to contact without phones hides WhatsApp Call & Time-Zone Guard
        activeContact = domesticContact
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("contact_timezone_guard_card").assertDoesNotExist()
        composeRule.onNodeWithTag("contact_action_whatsapp_call").assertDoesNotExist()
        composeRule.onNodeWithTag("contact_action_share_vcard").assertIsDisplayed()
    }

    @Test
    fun `Suite 2 RecentsScreen shows Gemini scam check only for spam, unknown, or foreign calls and strips PII and VoicemailScreen summarizes`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        val now = System.currentTimeMillis()

        val entries = listOf(
            CallLogEntry(
                id = 1L,
                number = "+14155550101",
                cachedName = "Alice Domestic",
                type = CallDirectionType.INCOMING,
                timestampMillis = now,
                spamVerdict = SpamVerdict.NONE,
            ),
            CallLogEntry(
                id = 2L,
                number = "+919876543210",
                cachedName = "Secret Client",
                type = CallDirectionType.INCOMING,
                timestampMillis = now - 60_000L,
                spamVerdict = SpamVerdict.HIGH_CONFIDENCE_SPAM,
                spamCategory = SpamCategory.TELEMARKETER,
                blockReasonLabel = "Telemarketer prefix",
                note = "Confidential merger note",
            ),
            CallLogEntry(
                id = 3L,
                number = "+442079460958",
                cachedName = null,
                type = CallDirectionType.MISSED,
                timestampMillis = now - 120_000L,
            ),
        )
        val voicemails = listOf(
            VoicemailItem(
                id = 99L,
                number = "+14155550188",
                senderName = "Jordan",
                timestampMillis = now,
                durationSeconds = 32L,
                transcription = "Hey, please send over the updated invoice before 5 PM.",
                isRead = false,
            )
        )
        var summarizedVm: VoicemailItem? = null
        var showVoicemail by mutableStateOf(false)

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                if (!showVoicemail) {
                    RecentsScreen(
                        groupedCalls = com.myphone.dialer.TestCallLogGrouping.group(entries),
                        activeFilter = RecentsFilter.ALL,
                        onSelectFilter = {},
                        onCallNumber = {},
                        onMessageNumber = {},
                        onEditBeforeCall = {},
                        onCreateContact = {},
                        onBlockWithPattern = {},
                        onDeleteCallEntry = {},
                        defaultCountryIso = "US",
                        onGeminiScamCheck = null,
                    )
                } else {
                    VoicemailScreen(
                        voicemails = voicemails,
                        voicemailNumber = "*86",
                        onCallVoicemail = {},
                        onCallNumber = {},
                        onMarkRead = {},
                        onDeleteVoicemail = {},
                        onGeminiSummarizeVoicemail = { summarizedVm = it },
                    )
                }
            }
        }

        // 1. Saved domestic non-spam entry -> no scam check action
        composeRule.onNodeWithText("Alice Domestic").performClick()
        composeRule.onNodeWithTag("recent_action_gemini_scam_check").assertDoesNotExist()

        // 2. Spam-flagged entry -> scam check shown and strips cachedName, note, and full subscriber digits
        composeRule.onNodeWithText("Secret Client").performClick()
        composeRule.onNodeWithTag("recent_action_gemini_scam_check").performScrollTo().assertIsDisplayed().performClick()
        val scamPrompt = clipboard.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
        assertTrue(scamPrompt.contains("+919876XXXXXX"))
        assertTrue(scamPrompt.contains(SpamCategory.TELEMARKETER.displayName))
        assertTrue(scamPrompt.contains("Telemarketer prefix"))
        assertFalse("Personal contact name must be stripped", scamPrompt.contains("Secret Client"))
        assertFalse("Personal note must be stripped", scamPrompt.contains("Confidential merger note"))
        assertFalse("Full subscriber number must be masked", scamPrompt.contains("9876543210"))

        // 3. Unknown / foreign caller -> scam check shown
        composeRule.onNodeWithText(PhoneDisplayFormatter.formatNumberForDisplay("+442079460958")).performClick()
        composeRule.onNodeWithTag("recent_action_gemini_scam_check").performScrollTo().assertIsDisplayed()
        assertNoEmojisInSemanticsTree()

        // 4. VoicemailScreen Gemini summary action
        showVoicemail = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("voicemail_action_gemini_summary").assertIsDisplayed().performClick()
        assertEquals(99L, summarizedVm?.id)
        assertNoEmojisInSemanticsTree()
    }

    @Test
    fun `Suite 3 CallbackReminderDialog Clock Alarm switch defaults off and fires AlarmClock parameters on confirm when enabled`() {
        val fixedNow = Instant.parse("2026-12-04T10:00:00Z").toEpochMilli()
        val expectedZoned = Instant.ofEpochMilli(fixedNow + 15L * 60_000L).atZone(ZoneId.systemDefault())
        var confirmedCount = 0
        var alarmPayload: Triple<Int, Int, String>? = null

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                CallbackReminderDialog(
                    phoneNumber = "+14155550101",
                    displayName = "Alice",
                    initialNote = "Send contract",
                    nowProvider = { fixedNow },
                    onDismiss = {},
                    onConfirm = { _, _ -> confirmedCount++ },
                    onLaunchClockAlarm = { h, m, msg -> alarmPayload = Triple(h, m, msg) },
                )
            }
        }

        withShortDialogIdleTimeout {
            composeRule.onNodeWithTag("callback_reminder_clock_alarm_switch").performScrollTo().assertIsOff()
            composeRule.onNodeWithTag("callback_reminder_save_button").performClick()
            assertEquals(1, confirmedCount)
            assertNull(alarmPayload)

            composeRule.onNodeWithTag("callback_reminder_clock_alarm_switch").performScrollTo().performClick().assertIsOn()
            composeRule.onNodeWithTag("callback_reminder_save_button").performClick()
            assertEquals(2, confirmedCount)
            val capturedPayload = checkNotNull(alarmPayload)
            assertEquals(expectedZoned.hour, capturedPayload.first)
            assertEquals(expectedZoned.minute, capturedPayload.second)
            assertEquals("Call back Alice: Send contract", capturedPayload.third)
            assertNoEmojisInSemanticsTree()
        }
    }

    @Test
    fun `Suite 3 DialpadSheet displays dialpad_timezone_guard_banner only for foreign off-hours numbers`() {
        val tokyoOffHoursMillis = Instant.parse("2026-12-04T14:30:00Z").toEpochMilli() // 23:30 JST
        val londonDayMillis = Instant.parse("2026-12-04T14:00:00Z").toEpochMilli() // 14:00 GMT

        var input by mutableStateOf("+14155550100")
        var nowMillis by mutableStateOf(tokyoOffHoursMillis)
        var morningAlarm: Triple<Int, Int, String>? = null

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                DialpadSheet(
                    input = input,
                    t9Matches = emptyList(),
                    tonesEnabled = false,
                    vibrateEnabled = false,
                    voicemailNumber = "*86",
                    onDigitClick = { input += it },
                    onBackspace = { input = input.dropLast(1) },
                    onClearAll = { input = "" },
                    onCall = {},
                    onCreateContact = {},
                    onDismiss = {},
                    defaultCountryIso = "US",
                    nowMillisProvider = { nowMillis },
                    userZoneId = ZoneId.of("America/New_York"),
                    onSetMorningAlarm = { h, m, label -> morningAlarm = Triple(h, m, label) },
                )
            }
        }

        // 1. Domestic US number -> hidden
        composeRule.onNodeWithTag("dialpad_timezone_guard_banner").assertDoesNotExist()

        // 2. Foreign business hours (+44 London at 14:00 GMT) -> hidden
        input = "+442079460958"
        nowMillis = londonDayMillis
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dialpad_timezone_guard_banner").assertDoesNotExist()

        // 3. Foreign off-hours (+81 Tokyo at 23:30 JST) -> banner shown & 9 AM Tokyo = 19:00 EST
        input = "+81312345678"
        nowMillis = tokyoOffHoursMillis
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dialpad_timezone_guard_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("timezone_set_morning_alarm_button").assertIsDisplayed().performClick()
        val capturedMorningAlarm = checkNotNull(morningAlarm)
        assertEquals(19, capturedMorningAlarm.first)
        assertEquals(0, capturedMorningAlarm.second)
        assertTrue(capturedMorningAlarm.third.contains("Japan"))
        assertNoEmojisInSemanticsTree()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h640dp-xhdpi")
    fun `Suite 3 DialpadSheet with active dialpad_timezone_guard_banner keeps 0-9 keypad and Call button visible on 360x640`() {
        val tokyoOffHoursMillis = Instant.parse("2026-12-04T14:30:00Z").toEpochMilli()

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                DialpadSheet(
                    input = "+81312345678",
                    t9Matches = emptyList(),
                    tonesEnabled = false,
                    vibrateEnabled = false,
                    voicemailNumber = "*86",
                    onDigitClick = {},
                    onBackspace = {},
                    onClearAll = {},
                    onCall = {},
                    onCreateContact = {},
                    onDismiss = {},
                    defaultCountryIso = "US",
                    nowMillisProvider = { tokyoOffHoursMillis },
                    userZoneId = ZoneId.of("America/New_York"),
                )
            }
        }

        composeRule.onNodeWithTag("dialpad_timezone_guard_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("timezone_set_morning_alarm_button").assertIsDisplayed()
        composeRule.onNodeWithTag("dialpad_key_1").assertIsDisplayed()
        composeRule.onNodeWithTag("dialpad_key_0").assertIsDisplayed()
        composeRule.onNodeWithText("Call").assertIsDisplayed()
        assertNoEmojisInSemanticsTree()
    }

    @Test
    fun `Suites 1, 2, 4 MainPhoneScreen surfaces Meeting Prep, Follow-Up WhatsApp and Gemini chips, and SharedContactImportDialog TTL save`() {
        val app = ApplicationProvider.getApplicationContext<MyPhoneApplication>()
        val clipboard = app.getSystemService(ClipboardManager::class.java)
        val fakeCalendar = FakeUiCalendarProvider()
        val previousCalendarProvider = ShadowContentResolver.getProvider(CalendarContract.Instances.CONTENT_URI)
        val lastCallField = CallManager::class.java.getDeclaredField("_lastCompletedCall").apply {
            isAccessible = true
        }
        @Suppress("UNCHECKED_CAST")
        val mutableLastCompleted = lastCallField.get(CallManager) as MutableStateFlow<CompletedCallFollowUp?>

        try {
            CallManager.clearLastCompletedCall()
            ShadowContentResolver.registerProviderInternal(CalendarContract.AUTHORITY, fakeCalendar)

            val now = System.currentTimeMillis()
            fakeCalendar.events += ContentValues().apply {
                put(CalendarContract.Instances.EVENT_ID, 801L)
                put(CalendarContract.Instances.TITLE, "Partner Roadmap Call")
                put(CalendarContract.Instances.BEGIN, now + 15 * 60_000L)
                put(CalendarContract.Instances.END, now + 45 * 60_000L)
                put(CalendarContract.Instances.AVAILABILITY, CalendarContract.Events.AVAILABILITY_BUSY)
                put(CalendarContract.Instances.EVENT_LOCATION, "https://meet.google.com/xyz-abcd-efg")
                put(CalendarContract.Instances.DESCRIPTION, "Dial-in: +1 650-555-0199 PIN: 123456#")
                put(CalendarContract.Instances.ALL_DAY, 0)
            }
            shadowOf(app).grantPermissions(Manifest.permission.READ_CALENDAR)

            val vm = MainViewModel(app)
            vm.refreshCalendarContext()
            val deadline = System.currentTimeMillis() + 15_000L
            while (vm.upcomingMeetingDialIn.value == null && System.currentTimeMillis() < deadline) {
                Thread.sleep(20L)
            }
            org.junit.Assert.assertNotNull("Timed out waiting for the meeting dial-in to load", vm.upcomingMeetingDialIn.value)

            mutableLastCompleted.value = CompletedCallFollowUp(
                number = "+14155550101",
                displayName = "Priya Sharma",
                direction = CallDirectionType.OUTGOING,
                durationSeconds = 45L,
                endedAtMillis = now,
                latestNote = "Follow up on quote",
            )

            composeRule.setContent {
                MyPhoneTheme(dynamicColor = false) {
                    MainPhoneScreen(
                        viewModel = vm,
                        onRequestDefaultDialer = {},
                        onRequestCallScreeningRole = {},
                    )
                }
            }

            // Meeting card Gemini Prep button
            composeRule.onNodeWithTag("next_meeting_dialin_card").assertIsDisplayed()
            composeRule.onNodeWithTag("meeting_dialin_gemini_prep").assertIsDisplayed().performClick()
            val meetingPrepPrompt = clipboard.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
            assertTrue(meetingPrepPrompt.contains("Partner Roadmap Call"))

            // Post-call follow-up card WhatsApp & Gemini chips (opened via vertical A-Z modal)
            composeRule.onNodeWithTag("post_call_followup_card").assertIsDisplayed()
            composeRule.onNodeWithTag("post_call_followup_open_actions").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("followup_action_try_whatsapp").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("followup_action_gemini").performScrollTo().assertIsDisplayed().performClick()
            val followUpPrompt = clipboard.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
            assertTrue(followUpPrompt.contains("Priya Sharma"))
            assertTrue(followUpPrompt.contains("Follow up on quote"))

            // SharedContactImportDialog hidden initially, opens on presentSharedContactImport, saves TTL contact
            composeRule.onNodeWithTag("shared_contact_import_dialog").assertDoesNotExist()
            vm.presentSharedContactImport(
                ParsedBusinessCard(
                    displayName = "Scanned Lens Lead",
                    primaryPhone = "+14155550198",
                    email = "lead@scanned.example",
                    postalAddress = "200 Market St, SF",
                    notes = "Scanned from conference badge",
                )
            )
            composeRule.waitForIdle()

            withShortDialogIdleTimeout {
                composeRule.onNodeWithTag("shared_contact_import_dialog").assertIsDisplayed()
                composeRule.onNodeWithTag("shared_import_name_input").assertTextContains("Scanned Lens Lead")
                composeRule.onNodeWithTag("shared_import_phone_input").assertTextContains("+14155550198")
                composeRule.onNodeWithTag("shared_import_email_input").assertTextContains("lead@scanned.example")
                composeRule.onNodeWithTag("shared_import_address_input").assertTextContains("200 Market St, SF")
                composeRule.onNodeWithTag("shared_import_notes_input").assertTextContains("Scanned from conference badge")

                composeRule.onNodeWithTag("shared_import_ttl_24h").performScrollTo().performClick()
                composeRule.onNodeWithTag("shared_import_save_button").performClick()
            }

            composeRule.onNodeWithTag("shared_contact_import_dialog").assertDoesNotExist()
            val saved = app.container.contactsRepository.getLocalContactsSnapshot()
                .firstOrNull { it.displayName == "Scanned Lens Lead" }
            assertNotNull("Expected temporary contact to be saved", saved)
            assertEquals("+14155550198", saved!!.primaryNumber)
            assertNotNull("Expected 24h TTL expiry timestamp", saved.expiresAtMillis)
            assertNoEmojisInSemanticsTree()
        } finally {
            CallManager.clearLastCompletedCall()
            ShadowContentResolver.registerProviderInternal(CalendarContract.AUTHORITY, previousCalendarProvider)
            shadowOf(app).denyPermissions(Manifest.permission.READ_CALENDAR)
            app.container.contactsRepository.getLocalContactsSnapshot(includeExpired = true)
                .filter { it.displayName == "Scanned Lens Lead" }
                .forEach { app.container.contactsRepository.deleteContact(it) }
        }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h640dp-xhdpi")
    fun `Suite 4 MainPhoneScreen search_bar_lens_button renders on 360x640 without crowding badge or breaking Contacts count`() {
        val app = ApplicationProvider.getApplicationContext<MyPhoneApplication>()
        val vm = MainViewModel(app)

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                MainPhoneScreen(
                    viewModel = vm,
                    onRequestDefaultDialer = {},
                    onRequestCallScreeningRole = {},
                )
            }
        }

        composeRule.onNodeWithText("Search all & actions").assertIsDisplayed()
        composeRule.onNodeWithText("v${BuildConfig.VERSION_NAME}").assertIsDisplayed()
        composeRule.onNodeWithTag("search_bar_lens_button").assertIsDisplayed()
        composeRule.onAllNodesWithText("Contacts").assertCountEquals(2)
        assertNoEmojisInSemanticsTree()

        // Typing into search bar hides Lens & version badge cleanly
        composeRule.onNode(hasSetTextAction()).performTextInput("Alice")
        composeRule.onNodeWithTag("search_bar_lens_button").assertDoesNotExist()
    }

    @Test
    fun `Suite 4 and Non-Regression CreateEditContactDialog, SharedContactImportDialog buttons, and BlockedNumbersScreen Tab 0`() {
        var scanClicked = false
        var dialedNumber: String? = null
        var whatsappNumber: String? = null
        var showImportDialog by mutableStateOf(true)
        var showCreateDialog by mutableStateOf(false)
        var showBlockedScreen by mutableStateOf(false)

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                when {
                    showImportDialog -> SharedContactImportDialog(
                        initialCard = ParsedBusinessCard(
                            displayName = "Badge Contact",
                            primaryPhone = "+14155550155",
                        ),
                        onDismiss = {},
                        onSave = { _, _, _, _, _, _ -> },
                        onDial = { dialedNumber = it },
                        onWhatsApp = { whatsappNumber = it },
                    )
                    showCreateDialog -> CreateEditContactDialog(
                        onDismiss = {},
                        onSave = { _, _, _, _, _ -> },
                        onScanWithLens = { scanClicked = true },
                    )
                    showBlockedScreen -> BlockedNumbersScreen(
                        rules = listOf(
                            BlockRule(
                                id = 1L,
                                rawPattern = "1800*",
                                normalizedPattern = "1800*",
                                kind = RuleKind.WILDCARD,
                                label = "Telemarketers",
                                enabled = true,
                            )
                        ),
                        blockedLogs = emptyList(),
                        settings = AppSettings(),
                        isDefaultDialer = true,
                        isCallScreeningHeld = true,
                        prefillPattern = null,
                        onConsumePrefillPattern = {},
                        onRequestDefaultDialer = {},
                        onRequestCallScreeningRole = {},
                        onToggleBlockUnknown = {},
                        onToggleAllowContactsBypass = {},
                        onAddRule = { _, _ -> AddRuleResult.ValidationError("unused") },
                        onUpdateRule = { _, _, _, _ -> AddRuleResult.ValidationError("unused") },
                        onToggleRule = { _, _ -> },
                        onDeleteRule = {},
                        onClearBlockedHistory = {},
                        onEvaluateTestNumber = { _, _ -> BlockDecision.Allowed },
                        onExportRulesToUri = { Result.success(0) },
                        onImportRulesFromUri = { throw AssertionError("Unused") },
                        onBack = {},
                    )
                }
            }
        }

        withShortDialogIdleTimeout {
            composeRule.onNodeWithTag("shared_import_dial_button").performScrollTo().assertIsEnabled().performClick()
            assertEquals("+14155550155", dialedNumber)

            composeRule.onNodeWithTag("shared_import_whatsapp_button").performScrollTo().assertIsEnabled().performClick()
            assertEquals("+14155550155", whatsappNumber)

            // Clearing phone disables Dial, WhatsApp, and Save
            composeRule.onNodeWithTag("shared_import_phone_input").performScrollTo().performTextReplacement("")
            composeRule.onNodeWithTag("shared_import_dial_button").assertIsNotEnabled()
            composeRule.onNodeWithTag("shared_import_whatsapp_button").assertIsNotEnabled()
            composeRule.onNodeWithTag("shared_import_save_button").assertIsNotEnabled()
            assertNoEmojisInSemanticsTree()

            showImportDialog = false
            showCreateDialog = true
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("contact_dialog_scan_lens_button").performScrollTo().assertIsDisplayed().performClick()
            assertTrue(scanClicked)
            assertNoEmojisInSemanticsTree()
        }

        showCreateDialog = false
        showBlockedScreen = true
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Blocked numbers & patterns").assertIsDisplayed()
        composeRule.onNodeWithText("1800*").performScrollTo().assertIsDisplayed()
        assertNoEmojisInSemanticsTree()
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
            java.util.concurrent.TimeUnit::class.java,
        )
        setTimeout.invoke(null, seconds, java.util.concurrent.TimeUnit.SECONDS)
        try {
            block()
        } finally {
            setTimeout.invoke(null, 60L, java.util.concurrent.TimeUnit.SECONDS)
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
