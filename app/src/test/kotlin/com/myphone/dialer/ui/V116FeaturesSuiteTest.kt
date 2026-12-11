package com.myphone.dialer.ui

import android.Manifest
import android.app.Application
import android.content.Intent
import android.media.AudioManager
import android.telecom.Call
import android.telecom.Connection
import android.telecom.TelecomManager
import android.telephony.SmsManager
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.LayoutInfo
import androidx.compose.ui.platform.InspectableValue
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.isDebugInspectorInfoEnabled
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.data.AppSettings
import com.myphone.dialer.data.ContactPhone
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.data.ThemeMode
import com.myphone.dialer.data.VipUrgentRingMode
import com.myphone.dialer.domain.blocking.BlockDecision
import com.myphone.dialer.domain.blocking.BlockReason
import com.myphone.dialer.domain.blocking.BlockRule
import com.myphone.dialer.domain.blocking.BlockingSettings
import com.myphone.dialer.domain.blocking.CallBlockingEvaluator
import com.myphone.dialer.domain.blocking.IncomingCallContext
import com.myphone.dialer.domain.blocking.RuleKind
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.domain.calllog.CallLogGrouper
import com.myphone.dialer.domain.calllog.RecentsFilter
import com.myphone.dialer.domain.contacts.ContactOccasionEvaluator
import com.myphone.dialer.domain.contacts.OccasionKind
import com.myphone.dialer.domain.spam.SpamAssessment
import com.myphone.dialer.domain.spam.SpamCategory
import com.myphone.dialer.domain.spam.SpamProtectionMode
import com.myphone.dialer.domain.spam.SpamVerdict
import com.myphone.dialer.domain.spam.TraiDndReporter
import com.myphone.dialer.domain.telecom.ClipboardOtpExtractor
import com.myphone.dialer.telecom.InCallUiState
import com.myphone.dialer.telecom.ManagedCallUi
import com.myphone.dialer.telecom.VipUrgentRingerController
import com.myphone.dialer.ui.incall.InCallScreen
import com.myphone.dialer.ui.settings.SettingsScreen
import com.myphone.dialer.ui.tabs.FavoritesScreen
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
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
class V116FeaturesSuiteTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `Delivery Pass lets unknown, wildcard, high-confidence spam, and Focus Shield ring through while STILL blocking Exact and User-Reported Spam`() {
        val now = 1_750_000_000_000L
        val appSettingsActive = AppSettings(
            blockUnknownPrivate = true,
            filterSuspectedSpam = true,
            spamProtectionMode = SpamProtectionMode.AUTO_REJECT_SPAM,
            strictTelemarketerScreening = true,
            strictFocusShieldEnabled = true,
            strictFocusShieldUntilMillis = now + 3_600_000L,
            deliveryPassEnabled = true,
            deliveryPassUntilMillis = now + 30L * 60_000L,
        )
        assertTrue(appSettingsActive.isDeliveryPassActive(now))
        assertEquals(30, appSettingsActive.deliveryPassRemainingMinutes(now))

        val rules = listOf(
            BlockRule(id = 1L, rawPattern = "140*", normalizedPattern = "140*", kind = RuleKind.WILDCARD),
            BlockRule(id = 2L, rawPattern = "+919999900000", normalizedPattern = "+919999900000", kind = RuleKind.EXACT),
        )
        val activeBlocking = appSettingsActive.toBlockingSettings(now)

        // Unknown/private caller -> allowed during Delivery Pass
        assertEquals(
            BlockDecision.Allowed,
            CallBlockingEvaluator.evaluate(
                IncomingCallContext(rawHandle = null, presentation = TelecomManager.PRESENTATION_RESTRICTED),
                rules,
                activeBlocking,
                nowMillis = now,
            ),
        )
        // Wildcard bridge caller -> allowed
        assertEquals(
            BlockDecision.Allowed,
            CallBlockingEvaluator.evaluate(
                IncomingCallContext(rawHandle = "1409988776", defaultCountryIso = "IN"),
                rules,
                activeBlocking,
                nowMillis = now,
            ),
        )
        // Auto-detected / high-confidence spam -> allowed
        assertEquals(
            BlockDecision.Allowed,
            CallBlockingEvaluator.evaluate(
                IncomingCallContext(
                    rawHandle = "+918044556677",
                    spamAssessment = SpamAssessment(verdict = SpamVerdict.HIGH_CONFIDENCE_SPAM),
                ),
                rules,
                activeBlocking,
                nowMillis = now,
            ),
        )
        // Unknown saved-bypass in Strict Focus Shield -> allowed
        assertEquals(
            BlockDecision.Allowed,
            CallBlockingEvaluator.evaluate(
                IncomingCallContext(rawHandle = "+919820012345", isSavedContact = false),
                rules,
                activeBlocking,
                nowMillis = now,
            ),
        )
        // EXACT rule -> STILL blocked!
        val exactDecision = CallBlockingEvaluator.evaluate(
            IncomingCallContext(rawHandle = "+919999900000", defaultCountryIso = "IN"),
            rules,
            activeBlocking,
            nowMillis = now,
        )
        assertTrue(exactDecision is BlockDecision.Blocked && exactDecision.reason == BlockReason.EXACT_RULE)

        // User-reported spam -> STILL blocked!
        val userSpamDecision = CallBlockingEvaluator.evaluate(
            IncomingCallContext(
                rawHandle = "+919820055555",
                spamAssessment = SpamAssessment(verdict = SpamVerdict.USER_REPORTED_SPAM),
            ),
            rules,
            activeBlocking,
            nowMillis = now,
        )
        assertTrue(userSpamDecision is BlockDecision.Blocked && userSpamDecision.reason == BlockReason.SUSPECTED_SPAM)

        // Auto-relock after expiry
        val expiredBlocking = appSettingsActive.toBlockingSettings(now + 31L * 60_000L)
        assertFalse(expiredBlocking.deliveryPassActive)
        val afterExpiry = CallBlockingEvaluator.evaluate(
            IncomingCallContext(rawHandle = "+919820012345", isSavedContact = false),
            rules,
            expiredBlocking,
            nowMillis = now + 31L * 60_000L,
        )
        assertTrue(afterExpiry is BlockDecision.Blocked)
    }

    @Test
    fun `RecentsScreen Delivery Pass chip opens preset dialog, shows active countdown banner, and triggers Relock now`() {
        var active by mutableStateOf(false)
        var activatedDuration = 0L

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                RecentsScreen(
                    groupedCalls = emptyList(),
                    activeFilter = RecentsFilter.ALL,
                    onSelectFilter = {},
                    onCallNumber = {},
                    onMessageNumber = {},
                    onEditBeforeCall = {},
                    onCreateContact = {},
                    onBlockWithPattern = {},
                    onDeleteCallEntry = {},
                    isDeliveryPassActive = active,
                    deliveryPassRemainingMinutes = 30,
                    onActivateDeliveryPass = { ms ->
                        activatedDuration = ms
                        active = true
                    },
                    onCancelDeliveryPass = { active = false },
                )
            }
        }

        composeRule.onNodeWithTag("recents_delivery_pass_chip").performScrollTo().performClick()
        composeRule.onNodeWithTag("delivery_pass_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("delivery_pass_preset_30m").performClick()
        assertEquals(30L * 60_000L, activatedDuration)

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("recents_delivery_pass_banner").assertIsDisplayed()
        assertNoEmojisInSemanticsTree()

        composeRule.onNodeWithTag("recents_delivery_pass_relock").performClick()
        composeRule.waitForIdle()
        assertFalse(active)
        composeRule.onNodeWithTag("recents_delivery_pass_banner").assertDoesNotExist()
    }

    @Test
    fun `VIP urgent ring escalation decision matrix and SettingsScreen controls work cleanly below Insights`() {
        assertFalse(
            VipUrgentRingerController.shouldTriggerUrgentRing(
                mode = VipUrgentRingMode.SECOND_CALL_WITHIN_2M,
                isVip = true,
                isRepeatWithin2Min = false,
                ringerMode = AudioManager.RINGER_MODE_VIBRATE,
                ringVolume = 0,
                maxRingVolume = 7,
            ),
        )
        assertTrue(
            VipUrgentRingerController.shouldTriggerUrgentRing(
                mode = VipUrgentRingMode.SECOND_CALL_WITHIN_2M,
                isVip = true,
                isRepeatWithin2Min = true,
                ringerMode = AudioManager.RINGER_MODE_VIBRATE,
                ringVolume = 0,
                maxRingVolume = 7,
            ),
        )
        assertTrue(
            VipUrgentRingerController.shouldTriggerUrgentRing(
                mode = VipUrgentRingMode.EVERY_VIP_CALL,
                isVip = true,
                isRepeatWithin2Min = false,
                ringerMode = AudioManager.RINGER_MODE_SILENT,
                ringVolume = 0,
                maxRingVolume = 7,
            ),
        )
        assertFalse(
            VipUrgentRingerController.shouldTriggerUrgentRing(
                mode = VipUrgentRingMode.EVERY_VIP_CALL,
                isVip = true,
                isRepeatWithin2Min = true,
                ringerMode = AudioManager.RINGER_MODE_NORMAL,
                ringVolume = 6,
                maxRingVolume = 7,
            ),
        )

        var selectedMode = VipUrgentRingMode.SECOND_CALL_WITHIN_2M
        var toggledContactId: Long? = null
        val contact = PhoneContact(
            id = 51L,
            displayName = "Mom",
            phones = listOf(ContactPhone("+919820011223", "Mobile")),
        )

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                SettingsScreen(
                    settings = AppSettings(vipUrgentRingMode = selectedMode),
                    isDefaultDialer = true,
                    isCallScreeningHeld = true,
                    onRequestDefaultDialer = {},
                    onRequestCallScreeningRole = {},
                    onOpenBlockedNumbers = {},
                    onSetFilterSpam = {},
                    onSetCallerIdSpam = {},
                    onSetThemeMode = {},
                    onSetDynamicColor = {},
                    onSetSortOrder = {},
                    onSetDialpadTones = {},
                    onSetVibrateActions = {},
                    onSetVoicemailNumber = {},
                    onSetQuickResponses = {},
                    onBack = {},
                    contacts = listOf(contact),
                    defaultCountryIso = "IN",
                    onSetVipUrgentRingMode = { selectedMode = it },
                    onToggleVipContact = { toggledContactId = it.id },
                )
            }
        }

        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("settings_vip_urgent_ring_row"))
        composeRule.onNodeWithTag("settings_vip_urgent_ring_row").performClick()
        composeRule.onNodeWithTag("vip_urgent_ring_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("vip_ring_option_every_call").performClick()
        assertEquals(VipUrgentRingMode.EVERY_VIP_CALL, selectedMode)

        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("settings_vip_contacts_row"))
        composeRule.onNodeWithTag("settings_vip_contacts_row").performClick()
        composeRule.onNodeWithTag("vip_contacts_manager_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("vip_contact_switch_51").performClick()
        assertEquals(51L, toggledContactId)
        assertNoEmojisInSemanticsTree()
    }

    @Test
    fun `Birthday and Anniversary nudges parse flexible dates, show on Favorites for non-favorites, persist in Vault, and contain zero emojis`() {
        val today = LocalDate.of(2026, 12, 4)
        assertEquals(4, ContactOccasionEvaluator.parseMonthDay("4 Dec 1990")?.dayOfMonth)
        assertEquals(12, ContactOccasionEvaluator.parseMonthDay("Dec 5, 2020")?.monthValue)

        val nonFavBirthday = PhoneContact(
            id = 201L,
            displayName = "Rohan Kapadia",
            phones = listOf(ContactPhone("+919892046247", "Mobile")),
            isFavorite = false,
            birthday = "1992-12-04",
        )
        val nonFavAnniversaryTomorrow = PhoneContact(
            id = 202L,
            displayName = "Meera Nair",
            phones = listOf(ContactPhone("+919820099988", "Mobile")),
            isFavorite = false,
            anniversary = "--12-05",
        )

        val upcoming = ContactOccasionEvaluator.findUpcomingOccasions(
            contacts = listOf(nonFavAnniversaryTomorrow, nonFavBirthday),
            today = today,
            maxDaysAhead = 1,
        )
        assertEquals(2, upcoming.size)
        assertEquals("Birthday today", upcoming[0].match.label)
        assertEquals("Anniversary tomorrow", upcoming[1].match.label)

        val wishText = ContactOccasionEvaluator.buildWishMessage("Rohan Kapadia", OccasionKind.BIRTHDAY, 0)
        assertTrue(wishText.contains("Rohan"))
        assertFalse(containsEmoji(wishText))

        var dismissedKeys by mutableStateOf(emptySet<String>())
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                FavoritesScreen(
                    contacts = listOf(nonFavBirthday),
                    frequentContacts = emptyList(),
                    onCallNumber = {},
                    onToggleFavorite = {},
                    onOpenContactDetail = {},
                    occasionToday = today,
                    defaultCountryIso = "IN",
                    dismissedOccasionKeys = dismissedKeys,
                    onDismissOccasion = { dismissedKeys = dismissedKeys + it },
                )
            }
        }
        composeRule.onNodeWithTag("occasion_nudge_card_201").assertIsDisplayed()
        composeRule.onNodeWithTag("occasion_whatsapp_wish_201").assertIsDisplayed()
        assertNoEmojisInSemanticsTree()

        composeRule.onNodeWithTag("occasion_dismiss_201").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("occasion_nudge_card_201").assertDoesNotExist()

        // Verify local SQLite + Vault round-trip preserves anniversary
        val app = ApplicationProvider.getApplicationContext<MyPhoneApplication>()
        assertTrue(
            app.container.contactsRepository.saveContact(
                displayName = "Vault Occasion Contact",
                phoneNumber = "+919811122233",
                birthday = "1995-12-04",
                anniversary = "2020-12-05",
            )
        )
        val json = app.container.vaultBackupRepository.exportVaultJson()
        val saved = app.container.contactsRepository.getLocalContactsSnapshot()
            .firstOrNull { it.displayName == "Vault Occasion Contact" }
        assertNotNull(saved)
        assertEquals("1995-12-04", saved!!.birthday)
        assertEquals("2020-12-05", saved.anniversary)
        assertTrue(json.contains("\"anniversary\": \"2020-12-05\""))

        app.container.contactsRepository.deleteContact(saved)
    }

    @Test
    fun `TRAI DND 1909 reporter formats Indian numbers accurately and only sends via SmsManager when opt-in checkbox is checked`() {
        val ts = ZonedDateTime.of(2026, 12, 4, 15, 30, 0, 0, ZoneId.of("UTC"))
            .toInstant()
            .toEpochMilli()

        assertEquals("9876543210", TraiDndReporter.extractIndianTenDigitNumber("+91 98765 43210", "IN"))
        assertEquals("1408001234", TraiDndReporter.extractIndianTenDigitNumber("01408001234", "IN"))
        assertNull(TraiDndReporter.extractIndianTenDigitNumber("+14155550199", "IN"))
        assertTrue(TraiDndReporter.isEligible("+919876543210", ts, "IN", ts + 60_000L))
        assertFalse(TraiDndReporter.isEligible("+919876543210", ts, "IN", ts + 4L * 86_400_000L))

        val formatted = TraiDndReporter.formatDndSms(
            category = SpamCategory.TELEMARKETER,
            tenDigitNumber = "9876543210",
            callTimestampMillis = ts,
            zoneId = ZoneId.of("UTC"),
        )
        assertEquals("Unsolicited telemarketing call, 9876543210, 04/12/26", formatted)

        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.SEND_SMS)
        @Suppress("DEPRECATION")
        val smsManager = app.getSystemService(SmsManager::class.java) ?: SmsManager.getDefault()
        shadowOf(smsManager).clearLastSentTextMessageParams()
        try {
            val entry = CallLogEntry(
                id = 77L,
                number = "+919876543210",
                cachedName = null,
                type = CallDirectionType.INCOMING,
                timestampMillis = System.currentTimeMillis() - 10_000L,
            )
            var sentTraiCount = 0

            composeRule.setContent {
                MyPhoneTheme(dynamicColor = false) {
                    RecentsScreen(
                        groupedCalls = com.myphone.dialer.TestCallLogGrouping.group(listOf(entry)),
                        activeFilter = RecentsFilter.ALL,
                        onSelectFilter = {},
                        onCallNumber = {},
                        onMessageNumber = {},
                        onEditBeforeCall = {},
                        onCreateContact = {},
                        onBlockWithPattern = {},
                        onDeleteCallEntry = {},
                        allCallLogs = listOf(entry),
                        defaultCountryIso = "IN",
                        onReportSpam = { _, _, _ -> },
                        onSendTraiDndReport = { _, _, body, _ ->
                            sentTraiCount++
                            TraiDndReporter.sendTraiReport(app, body)
                        },
                    )
                }
            }

            composeRule.onNodeWithText("43210", substring = true).performClick()
            composeRule.onNodeWithTag("recent_action_report_spam_77").performScrollTo().performClick()
            composeRule.onNodeWithTag("report_spam_trai_1909_checkbox").assertIsDisplayed()
            composeRule.onNodeWithTag("report_spam_trai_1909_preview", useUnmergedTree = true).assertIsDisplayed()
            assertNoEmojisInSemanticsTree()

            // Opt-in checkbox ticked -> sends via SmsManager to 1909
            composeRule.onNodeWithTag("report_spam_trai_1909_checkbox").performClick()
            composeRule.onNodeWithTag("report_spam_confirm_button").performClick()

            assertEquals(1, sentTraiCount)
            val sentMsg = shadowOf(smsManager).lastSentTextMessageParams
            assertNotNull(sentMsg)
            assertEquals("1909", sentMsg.destinationAddress)
            assertTrue(sentMsg.text.contains("9876543210"))
        } finally {
            shadowOf(smsManager).clearLastSentTextMessageParams()
            shadowOf(app).denyPermissions(Manifest.permission.SEND_SMS)
        }
    }

    @Test
    fun `ClipboardOtpExtractor and InCallScreen OTP pill send 4-8 digit codes with or without hash and keep pure white light surface`() {
        assertEquals(
            "482910",
            ClipboardOtpExtractor.extractOtp("Your HDFC OTP for Rs 5000 on 04/12/2026 ending xx9921 is 482910. Valid 10m."),
        )
        assertEquals("1234", ClipboardOtpExtractor.extractOtp("1234"))
        assertNull(ClipboardOtpExtractor.extractOtp("Meeting scheduled on 04/12/2026 at 10:30"))
        assertNull(ClipboardOtpExtractor.extractOtp("Order total Rs 4500 paid on 04/12/2026"))

        val prevInspector = isDebugInspectorInfoEnabled
        isDebugInspectorInfoEnabled = true
        val sentSequences = mutableListOf<String>()

        val app = ApplicationProvider.getApplicationContext<Application>()
        val cm = app.getSystemService(android.content.ClipboardManager::class.java)
        cm?.setPrimaryClip(android.content.ClipData.newPlainText("otp", "Use OTP 482910 to verify"))
        try {
            composeRule.setContent {
                val clipboard = LocalClipboardManager.current
                LaunchedEffect(Unit) {
                    clipboard.setText(androidx.compose.ui.text.AnnotatedString("Use OTP 482910 to verify"))
                }
                MyPhoneTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                    InCallScreen(
                        state = InCallUiState(
                            primaryCall = ManagedCallUi(
                                id = "otp-call-1",
                                number = "1800123456",
                                displayName = "Bank IVR",
                                state = Call.STATE_ACTIVE,
                                connectTimeMillis = System.currentTimeMillis() - 5_000L,
                                isHoldable = true,
                                isConference = false,
                                verificationStatus = Connection.VERIFICATION_STATUS_NOT_VERIFIED,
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
                        onSendDtmfSequence = { seq ->
                            sentSequences += seq
                            seq
                        },
                        isVipCaller = true,
                    )
                }
            }

            assertTrue(
                "InCallScreen must preserve Color.White under dark theme",
                Color.White in ancestorBackgroundColors(composeRule.onNodeWithTag("incall_caller_title")),
            )
            composeRule.onNodeWithTag("incall_vip_badge").assertIsDisplayed()
            composeRule.onNodeWithTag("incall_clipboard_otp_pill").assertIsDisplayed()
            composeRule.onNodeWithTag("incall_otp_send_digits").assertIsDisplayed()
            composeRule.onNodeWithTag("incall_otp_send_with_hash").assertIsDisplayed()
            assertNoEmojisInSemanticsTree()

            composeRule.onNodeWithTag("incall_otp_send_with_hash").performClick()
            assertEquals(listOf("482910#"), sentSequences)
            composeRule.onNodeWithTag("incall_clipboard_otp_pill").assertDoesNotExist()
        } finally {
            isDebugInspectorInfoEnabled = prevInspector
        }
    }

    @Test
    fun `AndroidManifest retains zero INTERNET and QUERY_ALL_PACKAGES permissions`() {
        val manifest = listOf(
            File("src/main/AndroidManifest.xml"),
            File("app/src/main/AndroidManifest.xml"),
        ).first { it.exists() }.readText(Charsets.UTF_8)
        assertFalse(manifest.contains(Manifest.permission.INTERNET))
        assertFalse(manifest.contains(Manifest.permission.QUERY_ALL_PACKAGES))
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

    private fun assertNoEmojisInSemanticsTree() {
        val roots = composeRule.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes()
        val dialogRoots = runCatching {
            composeRule.onAllNodes(isDialog(), useUnmergedTree = true).fetchSemanticsNodes()
        }.getOrDefault(emptyList())
        (roots + dialogRoots).forEach { checkNodeForEmojis(it) }
    }

    private fun checkNodeForEmojis(node: SemanticsNode) {
        val texts = node.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()
        val editable = node.config.getOrNull(SemanticsProperties.EditableText)?.text
        val descriptions = node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        (texts + listOfNotNull(editable) + descriptions).forEach { value ->
            assertFalse("UI semantics must not contain emojis: '$value'", containsEmoji(value))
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
