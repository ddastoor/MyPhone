package com.myphone.dialer.ui

import android.app.Application
import android.telecom.Call
import android.telecom.Connection
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.AnnotatedString
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.myphone.dialer.data.ContactPhone
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.data.ThemeMode
import com.myphone.dialer.data.VoiceCallNote
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.domain.calllog.DayBucket
import com.myphone.dialer.domain.calllog.GroupedCallLogItem
import com.myphone.dialer.domain.calllog.RecentsFilter
import com.myphone.dialer.domain.spam.SpamCategory
import com.myphone.dialer.domain.spam.SpamVerdict
import com.myphone.dialer.telecom.InCallUiState
import com.myphone.dialer.telecom.ManagedCallUi
import com.myphone.dialer.ui.components.VoiceMemosDialog
import com.myphone.dialer.ui.incall.InCallScreen
import com.myphone.dialer.ui.tabs.FavoritesScreen
import com.myphone.dialer.ui.tabs.RecentsScreen
import com.myphone.dialer.ui.theme.MyPhoneTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
class VisualRegressionScreenshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val roborazziOptions = RoborazziOptions(
        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01f),
    )

    private fun screenshotPath(fileName: String): String {
        val baseDir = if (File("app/src/test").exists()) {
            File("app/src/test/screenshots")
        } else {
            File("src/test/screenshots")
        }
        baseDir.mkdirs()
        return File(baseDir, fileName).path
    }

    private fun sampleContacts(): List<PhoneContact> = listOf(
        PhoneContact(
            id = 1L,
            displayName = "Aarav Mehta",
            phones = listOf(ContactPhone("+919820011223", "Mobile")),
            isFavorite = true,
            birthday = "1994-12-05",
        ),
        PhoneContact(
            id = 2L,
            displayName = "Diya Sharma",
            phones = listOf(ContactPhone("+919811144556", "Mobile")),
            isFavorite = true,
            anniversary = "--12-06",
        ),
        PhoneContact(
            id = 3L,
            displayName = "Mom",
            phones = listOf(ContactPhone("+919822200011", "Mobile")),
            isFavorite = true,
        ),
    )

    private fun sampleRecents(): List<GroupedCallLogItem> {
        val now = System.currentTimeMillis()
        val entry1 = CallLogEntry(
            id = 101L,
            number = "+919820011223",
            cachedName = "Aarav Mehta",
            type = CallDirectionType.INCOMING,
            timestampMillis = now - 120_000L,
            durationSeconds = 95L,
            numberLabel = "Mobile",
            isKnownContact = true,
            simLabel = "Jio",
            note = "Send tax invoice",
        )
        val entry2 = CallLogEntry(
            id = 102L,
            number = "+911408889999",
            cachedName = null,
            type = CallDirectionType.BLOCKED,
            timestampMillis = now - 300_000L,
            durationSeconds = 0L,
            blockReasonLabel = "Telemarketer series 140*",
            simLabel = "Airtel",
            spamVerdict = SpamVerdict.HIGH_CONFIDENCE_SPAM,
            spamCategory = SpamCategory.TELEMARKETER,
            spamReason = "TRAI 140x telemarketer prefix",
        )
        val entry3 = CallLogEntry(
            id = 103L,
            number = "+919811144556",
            cachedName = "Diya Sharma",
            type = CallDirectionType.MISSED,
            timestampMillis = now - 600_000L,
            durationSeconds = 0L,
            numberLabel = "Mobile",
            isKnownContact = true,
            simLabel = "Jio",
        )
        return listOf(
            GroupedCallLogItem(primaryEntry = entry1, entries = listOf(entry1), count = 1, dayBucket = DayBucket.TODAY),
            GroupedCallLogItem(primaryEntry = entry2, entries = listOf(entry2), count = 2, dayBucket = DayBucket.TODAY),
            GroupedCallLogItem(primaryEntry = entry3, entries = listOf(entry3), count = 1, dayBucket = DayBucket.TODAY),
        )
    }

    @Test
    fun recents_light_delivery_pass_and_occasion() {
        val contacts = sampleContacts()
        val recents = sampleRecents()
        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    RecentsScreen(
                        groupedCalls = recents,
                        activeFilter = RecentsFilter.ALL,
                        onSelectFilter = {},
                        onCallNumber = {},
                        onMessageNumber = {},
                        onEditBeforeCall = {},
                        onCreateContact = {},
                        onBlockWithPattern = {},
                        onDeleteCallEntry = {},
                        allCallLogs = recents.flatMap { it.entries },
                        contacts = contacts,
                        defaultCountryIso = "IN",
                        isDeliveryPassActive = true,
                        deliveryPassRemainingMinutes = 24,
                        occasionToday = LocalDate.of(2026, 12, 5),
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage(
            filePath = screenshotPath("recents_light_delivery_pass_and_occasion.png"),
            roborazziOptions = roborazziOptions,
        )
    }

    @Test
    fun recents_dark_blocked_and_spam() {
        val contacts = sampleContacts()
        val recents = sampleRecents()
        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    RecentsScreen(
                        groupedCalls = recents,
                        activeFilter = RecentsFilter.SPAM,
                        onSelectFilter = {},
                        onCallNumber = {},
                        onMessageNumber = {},
                        onEditBeforeCall = {},
                        onCreateContact = {},
                        onBlockWithPattern = {},
                        onDeleteCallEntry = {},
                        allCallLogs = recents.flatMap { it.entries },
                        contacts = contacts,
                        defaultCountryIso = "IN",
                        occasionToday = LocalDate.of(2026, 12, 5),
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage(
            filePath = screenshotPath("recents_dark_blocked_and_spam.png"),
            roborazziOptions = roborazziOptions,
        )
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-xhdpi")
    fun recents_compact_360x640() {
        val contacts = sampleContacts()
        val recents = sampleRecents()
        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    RecentsScreen(
                        groupedCalls = recents,
                        activeFilter = RecentsFilter.ALL,
                        onSelectFilter = {},
                        onCallNumber = {},
                        onMessageNumber = {},
                        onEditBeforeCall = {},
                        onCreateContact = {},
                        onBlockWithPattern = {},
                        onDeleteCallEntry = {},
                        allCallLogs = recents.flatMap { it.entries },
                        contacts = contacts,
                        defaultCountryIso = "IN",
                        occasionToday = LocalDate.of(2026, 12, 5),
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage(
            filePath = screenshotPath("recents_compact_360x640.png"),
            roborazziOptions = roborazziOptions,
        )
    }

    @Test
    @Config(qualifiers = "w384dp-h854dp-xxhdpi", fontScale = 1.3f)
    fun recents_oem_384x854_large_font_130() {
        val contacts = sampleContacts()
        val recents = sampleRecents()
        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    RecentsScreen(
                        groupedCalls = recents,
                        activeFilter = RecentsFilter.ALL,
                        onSelectFilter = {},
                        onCallNumber = {},
                        onMessageNumber = {},
                        onEditBeforeCall = {},
                        onCreateContact = {},
                        onBlockWithPattern = {},
                        onDeleteCallEntry = {},
                        allCallLogs = recents.flatMap { it.entries },
                        contacts = contacts,
                        defaultCountryIso = "IN",
                        occasionToday = LocalDate.of(2026, 12, 5),
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage(
            filePath = screenshotPath("recents_oem_384x854_large_font_130.png"),
            roborazziOptions = roborazziOptions,
        )
    }

    @Test
    fun favorites_grid_and_occasions() {
        val contacts = sampleContacts()
        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    FavoritesScreen(
                        contacts = contacts,
                        frequentContacts = contacts.take(2),
                        onCallNumber = {},
                        onToggleFavorite = {},
                        onOpenContactDetail = {},
                        occasionToday = LocalDate.of(2026, 12, 5),
                        defaultCountryIso = "IN",
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage(
            filePath = screenshotPath("favorites_grid_and_occasions.png"),
            roborazziOptions = roborazziOptions,
        )
    }

    @Test
    fun incall_incoming_vip_delivery_pass() {
        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                InCallScreen(
                    state = InCallUiState(
                        primaryCall = ManagedCallUi(
                            id = "vr-ring-1",
                            number = "+919822200011",
                            displayName = "Mom",
                            state = Call.STATE_RINGING,
                            connectTimeMillis = 0L,
                            isHoldable = false,
                            isConference = false,
                            verificationStatus = Connection.VERIFICATION_STATUS_PASSED,
                            simLabel = "Jio",
                        ),
                    ),
                    quickResponses = listOf("I'll call you right back."),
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
                    isDeliveryPassActive = true,
                    isVipCaller = true,
                    defaultCountryIso = "IN",
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage(
            filePath = screenshotPath("incall_incoming_vip_delivery_pass.png"),
            roborazziOptions = roborazziOptions,
        )
    }

    @Test
    fun incall_active_otp_pill() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                val clipboard = LocalClipboardManager.current
                clipboard.setText(AnnotatedString("Your HDFC Bank OTP is 482910. Valid for 5 mins."))
                CompositionLocalProvider(LocalClipboardManager provides clipboard) {
                    InCallScreen(
                        state = InCallUiState(
                            primaryCall = ManagedCallUi(
                                id = "vr-active-1",
                                number = "1800123456",
                                displayName = "Bank Support",
                                state = Call.STATE_ACTIVE,
                                connectTimeMillis = System.currentTimeMillis() - 42_000L,
                                isHoldable = true,
                                isConference = false,
                                verificationStatus = Connection.VERIFICATION_STATUS_NOT_VERIFIED,
                                simLabel = "Airtel",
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
                        isVipCaller = false,
                        defaultCountryIso = app.resources.configuration.locales[0].country.ifBlank { "IN" },
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage(
            filePath = screenshotPath("incall_active_otp_pill.png"),
            roborazziOptions = roborazziOptions,
        )
    }

    @Test
    fun recents_voice_memos_light() {
        val fixedTs = 1_700_000_000_000L
        val entry = CallLogEntry(
            id = 101L,
            number = "+919820012345",
            cachedName = "Khushnaz",
            type = CallDirectionType.OUTGOING,
            timestampMillis = fixedTs,
            durationSeconds = 42L,
            simLabel = "Jio",
        )
        val group = GroupedCallLogItem(
            primaryEntry = entry,
            entries = listOf(entry),
            count = 1,
            dayBucket = DayBucket.OLDER,
        )
        val note = VoiceCallNote(
            id = 1L,
            normalizedNumber = "+919820012345",
            filePath = "/data/user/0/com.myphone.dialer/files/voice_notes/vn_1.m4a",
            durationSeconds = 14,
            createdAtMillis = fixedTs,
        )
        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    RecentsScreen(
                        groupedCalls = listOf(group),
                        activeFilter = RecentsFilter.ALL,
                        onSelectFilter = {},
                        onCallNumber = {},
                        onMessageNumber = {},
                        onEditBeforeCall = {},
                        onCreateContact = {},
                        onBlockWithPattern = {},
                        onDeleteCallEntry = {},
                        contacts = listOf(
                            PhoneContact(1L, "Khushnaz", listOf(ContactPhone("+919820012345"))),
                        ),
                        defaultCountryIso = "IN",
                        voiceNotes = listOf(note),
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage(
            filePath = screenshotPath("recents_voice_memos_light.png"),
            roborazziOptions = roborazziOptions,
        )
    }

    @Test
    fun voice_memos_hub_dialog_dark() {
        val fixedTs = 1_700_000_000_000L
        val notes = listOf(
            VoiceCallNote(
                id = 1L,
                normalizedNumber = "+919820012345",
                filePath = "/data/user/0/com.myphone.dialer/files/voice_notes/vn_1.m4a",
                durationSeconds = 14,
                createdAtMillis = fixedTs,
            ),
            VoiceCallNote(
                id = 2L,
                normalizedNumber = "+14155550199",
                filePath = "/data/user/0/com.myphone.dialer/files/voice_notes/vn_2.m4a",
                durationSeconds = 28,
                createdAtMillis = fixedTs - 3_600_000L,
            ),
        )
        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    VoiceMemosDialog(
                        voiceNotes = notes,
                        contacts = listOf(
                            PhoneContact(1L, "Khushnaz", listOf(ContactPhone("+919820012345"))),
                        ),
                        playingVoiceNoteId = null,
                        defaultCountryIso = "IN",
                        onDismiss = {},
                        onTogglePlayVoiceNote = {},
                        onShareVoiceNote = { _, _ -> },
                        onCallNumber = {},
                        onDeleteVoiceNote = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNode(isDialog()).captureRoboImage(
            filePath = screenshotPath("voice_memos_hub_dialog_dark.png"),
            roborazziOptions = roborazziOptions,
        )
    }

    @Test
    fun recents_actions_modal_popup_light() {
        val fixedTs = 1_700_000_000_000L
        val entry = CallLogEntry(
            id = 601L,
            number = "+919820011223",
            cachedName = "Aarav Mehta",
            type = CallDirectionType.INCOMING,
            timestampMillis = fixedTs,
            durationSeconds = 95L,
            numberLabel = "Mobile",
            isKnownContact = true,
            simLabel = "Jio",
            note = "Send tax invoice",
        )
        val group = GroupedCallLogItem(
            primaryEntry = entry,
            entries = listOf(entry),
            count = 1,
            dayBucket = DayBucket.TODAY,
        )
        val note = VoiceCallNote(
            id = 88L,
            normalizedNumber = "+919820011223",
            filePath = "/data/user/0/com.myphone.dialer/files/voice_notes/vn_88.m4a",
            durationSeconds = 12,
            createdAtMillis = fixedTs + 30_000L,
            callLogId = 601L,
            callTimestampMillis = fixedTs,
        )
        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    RecentsScreen(
                        groupedCalls = listOf(group),
                        activeFilter = RecentsFilter.ALL,
                        onSelectFilter = {},
                        onCallNumber = {},
                        onMessageNumber = {},
                        onEditBeforeCall = {},
                        onCreateContact = {},
                        onBlockWithPattern = {},
                        onDeleteCallEntry = {},
                        allCallLogs = listOf(entry),
                        contacts = sampleContacts(),
                        defaultCountryIso = "IN",
                        onSaveCallNote = { _, _ -> },
                        onReportSpam = { _, _, _ -> },
                        onScheduleReminder = { _, _, _, _ -> },
                        onCalendarAction = {},
                        onDictateNoteForEntry = {},
                        onEmailCallRecap = { _, _ -> },
                        voiceNotes = listOf(note),
                        onToggleRecordVoiceNoteForEntry = {},
                        onTogglePlayVoiceNote = {},
                        onShareVoiceNote = { _, _ -> },
                        onSaveVoiceNoteToDrive = { _, _ -> },
                        onDeleteVoiceNote = {},
                        occasionToday = LocalDate.of(2026, 12, 5),
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("recent_row_601").performClick()
        composeRule.waitForIdle()
        composeRule.onNode(isDialog()).captureRoboImage(
            filePath = screenshotPath("recents_actions_modal_popup_light.png"),
            roborazziOptions = roborazziOptions,
        )
    }
}
