package com.myphone.dialer.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.telecom.Call
import android.view.View
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.data.AppSettings
import com.myphone.dialer.data.ContactPhone
import com.myphone.dialer.data.ContactSortOrder
import com.myphone.dialer.data.ContactTagsRepository
import com.myphone.dialer.data.HeadsetAutoAnswerMode
import com.myphone.dialer.data.IvrShortcut
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.data.VoiceCallNote
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.domain.calllog.CallContextSummary
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.domain.calllog.CallLogGrouper
import com.myphone.dialer.domain.calllog.RecentsFilter
import com.myphone.dialer.domain.contacts.ContactHygieneAnalyzer
import com.myphone.dialer.domain.telecom.PreCallContextChannel
import com.myphone.dialer.domain.telecom.SimRoutingRule
import com.myphone.dialer.telecom.CallManager
import com.myphone.dialer.telecom.CompletedCallFollowUp
import com.myphone.dialer.telecom.InCallUiState
import com.myphone.dialer.telecom.ManagedCallUi
import com.myphone.dialer.telecom.SimAccountOption
import com.myphone.dialer.ui.components.HelplineIvrDialog
import com.myphone.dialer.ui.components.ReceiveUpiQrDialog
import com.myphone.dialer.ui.dialpad.DialpadSheet
import com.myphone.dialer.ui.incall.InCallScreen
import com.myphone.dialer.ui.settings.SettingsScreen
import com.myphone.dialer.ui.tabs.ContactDetailSheet
import com.myphone.dialer.ui.tabs.ContactsScreen
import com.myphone.dialer.ui.tabs.CreateEditContactDialog
import com.myphone.dialer.ui.tabs.FavoritesScreen
import com.myphone.dialer.ui.tabs.RecentsScreen
import com.myphone.dialer.ui.theme.MyPhoneTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProductivityFeaturesUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `Feature 1 CreateEditContactDialog, ContactDetailSheet, ReceiveUpiQrDialog, and MainPhoneScreen overflow work offline without emojis`() {
        var savedUpi: String? = null
        var showCreateDialog by mutableStateOf(true)
        var showDetailSheet by mutableStateOf(false)
        var showReceiveDialog by mutableStateOf(false)

        val contact = PhoneContact(
            id = 10L,
            displayName = "Priya Sharma",
            phones = listOf(ContactPhone("+919876543210")),
        )

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                if (showCreateDialog) {
                    CreateEditContactDialog(
                        onDismiss = { showCreateDialog = false },
                        onSave = { _, _, _, _, _ -> },
                        onSaveWithUpi = { _, _, _, _, _, upiId, _ ->
                            savedUpi = upiId
                            showCreateDialog = false
                        },
                    )
                }
                if (showDetailSheet) {
                    ContactDetailSheet(
                        contact = contact,
                        recentCalls = emptyList(),
                        isBlocked = false,
                        onDismiss = { showDetailSheet = false },
                        onToggleFavorite = {},
                        onCallNumber = {},
                        onMessageNumber = {},
                        onEdit = {},
                        onBlockOrUnblock = {},
                        onDelete = {},
                        contactUpiId = "priya@okicici",
                        onSaveContactUpiId = { savedUpi = it },
                    )
                }
                if (showReceiveDialog) {
                    ReceiveUpiQrDialog(
                        personalUpiId = "dastoor@okicici",
                        personalUpiName = "Dastoor",
                        onDismiss = { showReceiveDialog = false },
                    )
                }
            }
        }

        withShortDialogIdleTimeout {
            composeRule.onNodeWithTag("contact_dialog_upi_id_field").assertIsDisplayed()
            composeRule.onNodeWithText("Name").performTextInput("Priya")
            composeRule.onNodeWithText("Phone number").performTextInput("+919876543210")
            composeRule.onNodeWithTag("contact_dialog_upi_id_field").performTextInput("priya@okicici")
            composeRule.onNodeWithText("Save").performClick()
        }
        assertEquals("priya@okicici", savedUpi)

        showDetailSheet = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("contact_detail_upi_id_row").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("priya@okicici").assertIsDisplayed()
        assertNoEmojisInSemanticsTree()
        showDetailSheet = false

        showReceiveDialog = true
        composeRule.waitForIdle()
        withShortDialogIdleTimeout {
            composeRule.onNodeWithTag("receive_upi_qr_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("receive_upi_amount_input").assertIsDisplayed().performTextInput("500")
            composeRule.onNodeWithTag("receive_upi_note_input").assertIsDisplayed().performTextInput("Dinner")
            composeRule.onNodeWithTag("receive_upi_qr_canvas").assertIsDisplayed()
            assertNoEmojisInSemanticsTree()
            composeRule.onNodeWithText("Close").performClick()
        }
    }

    @Test
    fun `Features 1 and 10 MainPhoneScreen overflow exposes Receive UPI QR and Helplines, and preserves Contacts node count`() {
        val app = RuntimeEnvironment.getApplication() as MyPhoneApplication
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

        // Preserve default MainPhoneScreen "Contacts" text node count == 2
        composeRule.onAllNodesWithText("Contacts").assertCountEquals(2)

        composeRule.runOnIdle { vm.selectTab(PhoneTab.CONTACTS) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("contacts_tag_filter_row").assertIsDisplayed()
        composeRule.onNodeWithTag("contacts_tag_filter_All").assertIsDisplayed()

        // Overflow menu opens Receive UPI QR and Helplines & IVR dialogs
        composeRule.onNodeWithContentDescription("More options").performClick()
        composeRule.onNodeWithTag("overflow_receive_upi_qr").assertIsDisplayed()
        composeRule.onNodeWithTag("overflow_ivr_helplines").assertIsDisplayed()

        withShortDialogIdleTimeout {
            composeRule.onNodeWithTag("overflow_receive_upi_qr").performClick()
            composeRule.onNodeWithTag("receive_upi_qr_dialog").assertIsDisplayed()
            composeRule.onNodeWithText("Close").performClick()
        }

        composeRule.onNodeWithContentDescription("More options").performClick()
        withShortDialogIdleTimeout {
            composeRule.onNodeWithTag("overflow_ivr_helplines").performClick()
            composeRule.onNodeWithTag("ivr_helplines_dialog").assertIsDisplayed()
            composeRule.onNodeWithText("Close").performClick()
        }
    }

    @Test
    fun `Feature 2 PreCallContextDialog launches from ContactDetailSheet and RecentsScreen with preset chips and channel`() {
        var contactCallPayload: Triple<PhoneContact, PreCallContextChannel, String>? = null
        var recentCallPayload: Triple<String, PreCallContextChannel, String>? = null
        var mode by mutableStateOf("detail")

        val contact = PhoneContact(1L, "Aarav", listOf(ContactPhone("+14155550101")))
        val now = System.currentTimeMillis()
        val entries = listOf(
            CallLogEntry(
                id = 11L,
                number = "+14155550101",
                cachedName = "Aarav",
                type = CallDirectionType.INCOMING,
                timestampMillis = now,
            )
        )

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                if (mode == "detail") {
                    ContactDetailSheet(
                        contact = contact,
                        recentCalls = emptyList(),
                        isBlocked = false,
                        onDismiss = {},
                        onToggleFavorite = {},
                        onCallNumber = {},
                        onMessageNumber = {},
                        onEdit = {},
                        onBlockOrUnblock = {},
                        onDelete = {},
                        onCallWithContext = { c, ch, msg ->
                            contactCallPayload = Triple(c, ch, msg)
                        },
                    )
                } else {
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
                        onCallWithContext = { num, ch, msg ->
                            recentCallPayload = Triple(num, ch, msg)
                        },
                    )
                }
            }
        }

        // From ContactDetailSheet
        withShortDialogIdleTimeout {
            composeRule.onNodeWithTag("contact_action_call_with_context").performScrollTo().assertIsDisplayed().performClick()
            composeRule.onNodeWithTag("pre_call_context_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("pre_call_preset_urgent").assertIsDisplayed()
            composeRule.onNodeWithTag("pre_call_preset_quick").assertIsDisplayed()
            composeRule.onNodeWithTag("pre_call_preset_gate").assertIsDisplayed().performClick()
            composeRule.onNodeWithTag("pre_call_channel_whatsapp").performClick()
            composeRule.onNodeWithTag("pre_call_send_and_dial_button").performClick()
        }
        assertEquals(PreCallContextChannel.WHATSAPP, contactCallPayload?.second)
        assertEquals("Calling now: At the gate / outside", contactCallPayload?.third)

        // From RecentsScreen expanded drawer
        mode = "recents"
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Aarav").performClick()
        withShortDialogIdleTimeout {
            composeRule.onNodeWithTag("recent_action_call_with_context").performScrollTo().assertIsDisplayed().performClick()
            composeRule.onNodeWithTag("pre_call_context_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("pre_call_preset_urgent").performClick()
            composeRule.onNodeWithTag("pre_call_channel_sms").performClick()
            composeRule.onNodeWithTag("pre_call_send_and_dial_button").performClick()
        }
        assertEquals("+14155550101", recentCallPayload?.first)
        assertEquals(PreCallContextChannel.SMS, recentCallPayload?.second)
        assertEquals("Calling now: Urgent - please pick up", recentCallPayload?.third)
    }

    @Test
    fun `Features 1, 3, 6, 7, 9 SettingsScreen exposes and drives all new settings and dialogs`() {
        var settings by mutableStateOf(AppSettings(personalUpiId = "me@okicici", personalUpiName = "Me"))
        var mergedCount = 0
        var normalizedCount = 0
        var savedRules: List<SimRoutingRule> = emptyList()

        val contacts = listOf(
            PhoneContact(1L, "Dup", listOf(ContactPhone("09876543210"))),
            PhoneContact(2L, "Dup", listOf(ContactPhone("+919876543210"))),
        )

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                SettingsScreen(
                    settings = settings,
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
                    contacts = contacts,
                    onSetPersonalUpi = { id, name -> settings = settings.copy(personalUpiId = id, personalUpiName = name) },
                    onSetHeadsetAutoAnswerMode = { settings = settings.copy(headsetAutoAnswerMode = it) },
                    onSetHeadsetAutoAnswerDelaySeconds = { settings = settings.copy(headsetAutoAnswerDelaySeconds = it) },
                    onSetRaiseToEarSwitchEnabled = { settings = settings.copy(raiseToEarSwitchEnabled = it) },
                    onMergeDuplicateContacts = { mergedCount++ },
                    onNormalizeContactsE164 = { normalizedCount++ },
                    availableSims = listOf(
                        SimAccountOption(0, "SIM 1", accountId = "s1"),
                        SimAccountOption(1, "SIM 2", accountId = "s2"),
                    ),
                    availableTags = ContactTagsRepository.PREDEFINED_TAGS,
                    onSetSimRoutingRules = {
                        savedRules = it
                        settings = settings.copy(simRoutingRules = it)
                    },
                    onSetFocusShieldAutoReplyEnabled = { settings = settings.copy(focusShieldAutoReplyEnabled = it) },
                    contactHygieneReport = ContactHygieneAnalyzer.analyze(contacts, "IN"),
                    defaultCountryIso = "IN",
                )
            }
        }

        // Feature 9 Focus Shield Auto-Reply switch
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("settings_focus_auto_reply_switch"))
        composeRule.onNodeWithTag("settings_focus_auto_reply_switch").assertIsOff().performClick()
        assertTrue(settings.focusShieldAutoReplyEnabled)
        composeRule.onNodeWithTag("settings_focus_auto_reply_switch").assertIsOn()

        // Feature 3 Headset Auto-Answer dialog
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("settings_headset_auto_answer_row"))
        withShortDialogIdleTimeout {
            composeRule.onNodeWithTag("settings_headset_auto_answer_row").performClick()
            composeRule.onNodeWithText("Favorites & VIP").performClick()
            composeRule.onNodeWithText("10s").performClick()
            composeRule.onNodeWithText("Done").performClick()
        }
        assertEquals(HeadsetAutoAnswerMode.FAVORITES_AND_VIP, settings.headsetAutoAnswerMode)
        assertEquals(10, settings.headsetAutoAnswerDelaySeconds)

        // Feature 3 Raise to Ear switch
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("settings_raise_to_ear_switch"))
        composeRule.onNodeWithTag("settings_raise_to_ear_switch").assertIsOff().performClick()
        assertTrue(settings.raiseToEarSwitchEnabled)

        // Feature 7 Smart SIM Routing Rules dialog
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("settings_sim_routing_rules_row"))
        withShortDialogIdleTimeout {
            composeRule.onNodeWithTag("settings_sim_routing_rules_row").performClick()
            composeRule.onNodeWithTag("sim_routing_rules_dialog").assertIsDisplayed()
            composeRule.onNodeWithText("VIP").performClick()
            composeRule.onNodeWithText("Add rule").performClick()
            composeRule.onNodeWithText("Save").performClick()
        }
        assertEquals(1, savedRules.size)
        assertEquals("VIP", savedRules.first().contactTag)

        // Feature 1 Personal UPI & Receive QR button
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("settings_personal_upi_row"))
        composeRule.onNodeWithTag("settings_personal_upi_row").assertIsDisplayed()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("settings_receive_upi_qr_button"))
        withShortDialogIdleTimeout {
            composeRule.onNodeWithTag("settings_receive_upi_qr_button").performClick()
            composeRule.onNodeWithTag("receive_upi_qr_dialog").assertIsDisplayed()
            composeRule.onNodeWithText("Close").performClick()
        }

        // Feature 6 Contact Cleanup dialog
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("settings_contact_cleanup_button"))
        withShortDialogIdleTimeout {
            composeRule.onNodeWithTag("settings_contact_cleanup_button").performClick()
            composeRule.onNodeWithTag("contact_cleanup_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("contact_cleanup_merge_button").performClick()
            composeRule.onNodeWithTag("contact_cleanup_format_e164_button").performClick()
            composeRule.onNodeWithText("Close").performClick()
        }
        assertEquals(1, mergedCount)
        assertEquals(1, normalizedCount)
        assertNoEmojisInSemanticsTree()
    }

    @Test
    fun `Feature 4 ContactsScreen filters by VIP tag and ContactDetailSheet toggles contact tags`() {
        val c1 = PhoneContact(1L, "Alice VIP", listOf(ContactPhone("+14155550101")))
        val c2 = PhoneContact(2L, "Bob Regular", listOf(ContactPhone("+14155550102")))
        val key1 = PhoneNumberNormalizer.normalizeLookupKey("+14155550101", "US")

        var selectedFilter by mutableStateOf<String?>(null)
        var assignedTags by mutableStateOf(setOf("VIP"))
        var showDetail by mutableStateOf(false)

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                if (!showDetail) {
                    ContactsScreen(
                        contacts = listOf(c1, c2),
                        sortOrder = ContactSortOrder.FIRST_NAME,
                        onCreateContact = {},
                        onOpenContactDetail = { showDetail = true },
                        onCallNumber = {},
                        contactTagsByPhoneKey = mapOf(key1 to assignedTags),
                        availableTags = ContactTagsRepository.PREDEFINED_TAGS,
                        selectedTagFilter = selectedFilter,
                        onSelectTagFilter = { selectedFilter = it },
                        defaultCountryIso = "US",
                    )
                } else {
                    ContactDetailSheet(
                        contact = c1,
                        recentCalls = emptyList(),
                        isBlocked = false,
                        onDismiss = { showDetail = false },
                        onToggleFavorite = {},
                        onCallNumber = {},
                        onMessageNumber = {},
                        onEdit = {},
                        onBlockOrUnblock = {},
                        onDelete = {},
                        contactTags = assignedTags,
                        availableTags = ContactTagsRepository.PREDEFINED_TAGS,
                        onToggleTag = { tag ->
                            assignedTags = if (tag in assignedTags) assignedTags - tag else assignedTags + tag
                        },
                        onAddCustomTag = { tag -> assignedTags = assignedTags + tag },
                    )
                }
            }
        }

        composeRule.onNodeWithTag("contacts_tag_filter_row").assertIsDisplayed()
        composeRule.onNodeWithTag("contacts_tag_filter_All").assertIsDisplayed()
        composeRule.onNodeWithText("Alice VIP").assertIsDisplayed()
        composeRule.onNodeWithText("Bob Regular").assertIsDisplayed()

        composeRule.onNodeWithTag("contacts_tag_filter_VIP").performClick()
        assertEquals("VIP", selectedFilter)
        composeRule.onNodeWithText("Alice VIP").assertIsDisplayed()
        composeRule.onNodeWithText("Bob Regular").assertDoesNotExist()

        composeRule.onNodeWithTag("contacts_tag_filter_All").performClick()
        assertEquals(null, selectedFilter)
        composeRule.onNodeWithText("Bob Regular").assertIsDisplayed()

        showDetail = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("contact_tags_section").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("contact_tag_chip_Work").performScrollTo().performClick()
        assertTrue("Work" in assignedTags)
        composeRule.onNodeWithTag("contact_add_custom_tag_button").assertIsDisplayed()
    }

    @Test
    fun `Feature 5 FavoritesScreen and InCallScreen render occasion badges only when in 0-to-2 day window`() {
        val favWithBirthday = PhoneContact(
            id = 31L,
            displayName = "Maya",
            phones = listOf(ContactPhone("+14155550111")),
            isFavorite = true,
            birthday = "1995-12-05",
        )
        val favNoOccasion = PhoneContact(
            id = 32L,
            displayName = "Leo",
            phones = listOf(ContactPhone("+14155550112")),
            isFavorite = true,
            birthday = "1995-12-20",
        )

        var showInCall by mutableStateOf(false)
        var inCallOccasion by mutableStateOf<String?>("Birthday tomorrow")

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                if (!showInCall) {
                    FavoritesScreen(
                        contacts = listOf(favWithBirthday, favNoOccasion),
                        frequentContacts = emptyList(),
                        onCallNumber = {},
                        onToggleFavorite = {},
                        onOpenContactDetail = {},
                        occasionToday = LocalDate.of(2026, 12, 4),
                    )
                } else {
                    InCallScreen(
                        state = InCallUiState(
                            primaryCall = ManagedCallUi(
                                id = "c-occ",
                                number = "+14155550111",
                                displayName = "Maya",
                                state = Call.STATE_ACTIVE,
                                connectTimeMillis = 1000L,
                                isHoldable = true,
                                isConference = false,
                                verificationStatus = 0,
                            ),
                            callContext = CallContextSummary(
                                lastCallSummary = "Last call: Incoming",
                                occasionLabel = inCallOccasion,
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

        composeRule.onNodeWithTag("favorite_occasion_badge_31", useUnmergedTree = true).assertIsDisplayed()
        // Shown on the badge and on the occasion card above the list.
        composeRule.onAllNodesWithText("Birthday tomorrow", useUnmergedTree = true).onFirst().assertIsDisplayed()
        composeRule.onNodeWithTag("favorite_occasion_badge_32", useUnmergedTree = true).assertDoesNotExist()

        showInCall = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("incall_occasion_badge").assertIsDisplayed()
        // Shown on the badge and on the occasion card above the list.
        composeRule.onAllNodesWithText("Birthday tomorrow", useUnmergedTree = true).onFirst().assertIsDisplayed()

        inCallOccasion = null
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("incall_occasion_badge").assertDoesNotExist()
    }

    @Test
    fun `Features 8 and 10 post_call_followup_card, ContactDetailSheet voice notes, and HelplineIvrDialog work end-to-end`() {
        val app = RuntimeEnvironment.getApplication() as MyPhoneApplication
        shadowOf(app).denyPermissions(Manifest.permission.RECORD_AUDIO)

        val vm = MainViewModel(app)
        val lastCallField = CallManager::class.java.getDeclaredField("_lastCompletedCall").apply {
            isAccessible = true
        }
        @Suppress("UNCHECKED_CAST")
        val mutableFollowUp = lastCallField.get(CallManager) as MutableStateFlow<CompletedCallFollowUp?>
        val prevFollowUp = mutableFollowUp.value

        val requestedPermissions = mutableListOf<Any?>()
        val fakeOwner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry: ActivityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(
                    requestCode: Int,
                    contract: ActivityResultContract<I, O>,
                    input: I,
                    options: ActivityOptionsCompat?,
                ) {
                    requestedPermissions += input
                }
            }
        }

        var showVoiceNotesDetail by mutableStateOf(false)
        var showHelplines by mutableStateOf(false)
        var playedId: Long? = null
        var deletedId: Long? = null
        var dialedHelpline: String? = null

        try {
            mutableFollowUp.value = CompletedCallFollowUp(
                number = "+14155550101",
                displayName = "Alice",
                direction = CallDirectionType.INCOMING,
                durationSeconds = 90L,
                endedAtMillis = System.currentTimeMillis(),
                holdDurationSeconds = 75L,
            )

            composeRule.setContent {
                CompositionLocalProvider(LocalActivityResultRegistryOwner provides fakeOwner) {
                    MyPhoneTheme(dynamicColor = false) {
                        if (!showVoiceNotesDetail && !showHelplines) {
                            MainPhoneScreen(
                                viewModel = vm,
                                onRequestDefaultDialer = {},
                                onRequestCallScreeningRole = {},
                            )
                        } else if (showVoiceNotesDetail) {
                            ContactDetailSheet(
                                contact = PhoneContact(1L, "Alice", listOf(ContactPhone("+14155550101"))),
                                recentCalls = emptyList(),
                                isBlocked = false,
                                onDismiss = {},
                                onToggleFavorite = {},
                                onCallNumber = {},
                                onMessageNumber = {},
                                onEdit = {},
                                onBlockOrUnblock = {},
                                onDelete = {},
                                voiceNotes = listOf(
                                    VoiceCallNote(
                                        id = 7L,
                                        normalizedNumber = "+14155550101",
                                        filePath = "/tmp/vn.m4a",
                                        durationSeconds = 14,
                                        createdAtMillis = System.currentTimeMillis(),
                                    )
                                ),
                                onStartStopVoiceNote = {},
                                onTogglePlayVoiceNote = { playedId = it.id },
                                onDeleteVoiceNote = { deletedId = it.id },
                            )
                        } else {
                            HelplineIvrDialog(
                                shortcuts = listOf(
                                    IvrShortcut(1L, "+18005551234", "Support", ",1,,0#"),
                                ),
                                contacts = listOf(
                                    PhoneContact(9L, "Bank Care", listOf(ContactPhone("+18005551234"))),
                                ),
                                onDismiss = {},
                                onDialHelpline = { dialedHelpline = it },
                            )
                        }
                    }
                }
            }

            // Follow-up card shows Hold 01:15 badge and Voice Memo chip; tapping requests RECORD_AUDIO ONLY on tap
            composeRule.onNodeWithTag("post_call_followup_card").assertIsDisplayed()
            composeRule.onNodeWithTag("followup_hold_duration_badge").assertIsDisplayed()
            composeRule.onNodeWithText("Hold 01:15", useUnmergedTree = true).assertIsDisplayed()
            assertEquals(PackageManager.PERMISSION_DENIED, app.checkSelfPermission(Manifest.permission.RECORD_AUDIO))
            assertTrue(requestedPermissions.isEmpty())

            composeRule.onNodeWithTag("post_call_followup_open_actions").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("followup_action_voice_note").performScrollTo().assertIsDisplayed().performClick()
            assertTrue(Manifest.permission.RECORD_AUDIO in requestedPermissions)
            composeRule.onNodeWithTag("followup_actions_modal_close").performClick()
            composeRule.waitForIdle()

            // When holdDurationSeconds == 0L, badge is absent
            mutableFollowUp.value = mutableFollowUp.value?.copy(holdDurationSeconds = 0L)
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("followup_hold_duration_badge").assertDoesNotExist()

            // ContactDetailSheet voice notes section
            showVoiceNotesDetail = true
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("contact_voice_notes_section").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("contact_record_voice_note_button").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("voice_note_play_7").performScrollTo().performClick()
            assertEquals(7L, playedId)
            composeRule.onNodeWithTag("voice_note_delete_7").performScrollTo().performClick()
            assertEquals(7L, deletedId)

            // HelplineIvrDialog groups and dials IVR sequence in 1 tap
            showVoiceNotesDetail = false
            showHelplines = true
            composeRule.waitForIdle()
            withShortDialogIdleTimeout {
                composeRule.onNodeWithTag("ivr_helplines_dialog").assertIsDisplayed()
                composeRule.onNodeWithText("Bank Care").assertIsDisplayed()
                composeRule.onNodeWithContentDescription("Dial Support").performClick()
            }
            assertEquals("+18005551234,1,,0#", dialedHelpline)
        } finally {
            mutableFollowUp.value = prevFollowUp
        }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h640dp-xhdpi")
    fun `Compact 360x640 preserves DialpadSheet with Helplines button and pure white InCallScreen with occasion badge`() {
        var helplinesClicked = false
        var showInCall by mutableStateOf(false)
        var hostView: View? = null

        composeRule.setContent {
            hostView = LocalView.current
            MyPhoneTheme(dynamicColor = false) {
                if (!showInCall) {
                    DialpadSheet(
                        input = "",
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
                        onOpenHelplines = { helplinesClicked = true },
                    )
                } else {
                    InCallScreen(
                        state = InCallUiState(
                            primaryCall = ManagedCallUi(
                                id = "compact-1",
                                number = "+14155550101",
                                displayName = "Maya",
                                state = Call.STATE_ACTIVE,
                                connectTimeMillis = 1000L,
                                isHoldable = true,
                                isConference = false,
                                verificationStatus = 0,
                            ),
                            callContext = CallContextSummary(
                                lastCallSummary = "Last call: Outgoing",
                                occasionLabel = "Birthday today",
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

        // All 12 dialpad keys + Call + dialpad_helplines_button visible without clipping on 360x640
        listOf('1', '2', '3', '4', '5', '6', '7', '8', '9', '*', '0', '#').forEach { key ->
            composeRule.onNodeWithTag("dialpad_key_$key").assertIsDisplayed()
        }
        composeRule.onNodeWithText("Call").assertIsDisplayed()
        composeRule.onNodeWithTag("dialpad_helplines_button").assertIsDisplayed().performClick()
        assertTrue(helplinesClicked)

        // Compact 360x640 InCallScreen with occasion badge preserves #FFFFFF canvas & visible End Call button
        showInCall = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("incall_occasion_badge").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("End call").assertIsDisplayed()

        composeRule.runOnUiThread {
            val view = requireNotNull(hostView)
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            try {
                view.draw(Canvas(bitmap))
                assertEquals(Color.White, Color(bitmap.getPixel(4, 4)))
            } finally {
                bitmap.recycle()
            }
        }
    }

    private fun assertNoEmojisInSemanticsTree() {
        val roots = composeRule.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes()
        val dialogRoots = runCatching {
            composeRule.onAllNodes(isDialog(), useUnmergedTree = true).fetchSemanticsNodes()
        }.getOrDefault(emptyList())
        (roots + dialogRoots).forEach { root -> checkNodeForEmojis(root) }
    }

    private fun checkNodeForEmojis(node: SemanticsNode) {
        val texts = node.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()
        val editable = node.config.getOrNull(SemanticsProperties.EditableText)?.text
        val descriptions = node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        (texts + listOfNotNull(editable) + descriptions).forEach { value ->
            assertFalse("UI text/description must not contain emojis: '$value'", containsEmoji(value))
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
}
