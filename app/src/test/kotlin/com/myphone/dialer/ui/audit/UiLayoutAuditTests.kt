package com.myphone.dialer.ui.audit

import android.telecom.Call
import android.telecom.Connection
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performScrollToIndex
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.data.ContactPhone
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.data.ThemeMode
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.domain.calllog.DayBucket
import com.myphone.dialer.domain.calllog.GroupedCallLogItem
import com.myphone.dialer.domain.calllog.RecentsFilter
import com.myphone.dialer.domain.dialing.WrongNumberCheck
import com.myphone.dialer.domain.spam.SpamCategory
import com.myphone.dialer.domain.spam.SpamVerdict
import com.myphone.dialer.domain.telecom.VoiceMessageSender
import com.myphone.dialer.telecom.HoldReminder
import com.myphone.dialer.telecom.InCallUiState
import com.myphone.dialer.telecom.ManagedCallUi
import com.myphone.dialer.telecom.UnansweredOutgoingNotePrompt
import com.myphone.dialer.ui.MainPhoneScreen
import com.myphone.dialer.ui.MainViewModel
import com.myphone.dialer.ui.PhoneTab
import com.myphone.dialer.ui.SubDestination
import com.myphone.dialer.ui.dialpad.DialpadSheet
import com.myphone.dialer.ui.dialpad.WrongNumberDialog
import com.myphone.dialer.ui.incall.BatteryStatus
import com.myphone.dialer.ui.incall.InCallScreen
import com.myphone.dialer.ui.incall.UnansweredCallNoteOverlay
import com.myphone.dialer.ui.incall.UnansweredNoteFlowPhase
import com.myphone.dialer.ui.incall.VoiceMessageDraft
import com.myphone.dialer.ui.tabs.RecentsScreen
import com.myphone.dialer.ui.theme.MyPhoneTheme
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.time.LocalDate

/**
 * The same catalog of screens, rendered with stress content (very long names and notes, many rows,
 * every badge at once), audited by [UiLayoutAuditor]. Each subclass fixes one viewport / font size.
 */
abstract class UiLayoutAuditTests {

    @get:Rule
    val composeRule = createComposeRule()

    /** Short name of this viewport for the report, e.g. "360x640 @1.3". */
    protected abstract val viewport: String

    protected val app: MyPhoneApplication
        get() = ApplicationProvider.getApplicationContext()

    // ----- stress content -----

    private val longName = "Maximilian Alexander Featherstonehaugh-Montgomery"
    private val hindiName = "राजेश कुमार श्रीवास्तव"
    private val longNote = "Discuss the revised quotation, delivery dates for the second floor, " +
        "the pending GST invoice and whether the site visit can move to Saturday morning"

    private fun seedRepositories() {
        val container = app.container
        val contacts = listOf(
            Triple(longName, "+447946095812", true),
            Triple(hindiName, "+919820011223", true),
            Triple("Mom", "+919822200011", true),
            Triple("Dr. Priya Venkataraman (Apollo Hospitals, Greams Road)", "+914428293333", false),
            Triple("A", "+919811144556", false),
        )
        for ((name, number, fav) in contacts) {
            container.contactsRepository.saveContact(
                displayName = name,
                phoneNumber = number,
                isFavorite = fav,
                email = "very.long.email.address.for.testing@example-company-domain.co.in",
                notes = longNote,
                postalAddress = "Flat 1204, Tower B, Lodha Bellissimo, N. M. Joshi Marg, Mahalaxmi, Mumbai 400011",
            )
        }
        val now = System.currentTimeMillis()
        val calls = listOf(
            Triple("+447946095812", CallDirectionType.INCOMING, 3_725L),
            Triple("+919820011223", CallDirectionType.MISSED, 0L),
            Triple("+911408889999", CallDirectionType.BLOCKED, 0L),
            Triple("+914428293333", CallDirectionType.OUTGOING, 65L),
            Triple("+18005551234", CallDirectionType.REJECTED, 0L),
            Triple("+919811144556", CallDirectionType.INCOMING, 12L),
        )
        calls.forEachIndexed { index, (number, type, duration) ->
            for (repeat in 0 until 3) {
                container.callLogRepository.recordLocalCall(
                    number = number,
                    type = type,
                    durationSeconds = duration,
                    timestampMillis = now - (index * 3 + repeat) * 3_600_000L,
                    blockReasonLabel = if (type == CallDirectionType.BLOCKED) "Telemarketer series 140* (TRAI)" else null,
                    simLabel = if (index % 2 == 0) "Jio 4G VoLTE" else "Airtel",
                )
            }
        }
        container.callbackRemindersRepository.scheduleReminder(
            phoneNumber = "+447946095812",
            displayName = longName,
            noteText = longNote,
            remindAtMillis = now + 3_600_000L,
            defaultCountryIso = "IN",
        )
        container.contactsRepository.refresh()
        container.callLogRepository.refresh()
    }

    private fun renderApp(navigate: (MainViewModel) -> Unit = {}): MainViewModel {
        seedRepositories()
        val vm = MainViewModel(app)
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                MainPhoneScreen(viewModel = vm, onRequestDefaultDialer = {}, onRequestCallScreeningRole = {})
            }
        }
        composeRule.waitUntil(10_000) { vm.contactsFlow.value.isNotEmpty() && vm.callLogsFlow.value.isNotEmpty() }
        composeRule.runOnIdle { navigate(vm) }
        composeRule.waitForIdle()
        return vm
    }

    // ----- reporting -----

    private val failOn = setOf(
        UiLayoutAuditor.Kind.TEXT_CUT,
        UiLayoutAuditor.Kind.CLIPPED,
        UiLayoutAuditor.Kind.UNREACHABLE,
        UiLayoutAuditor.Kind.SMALL_TARGET,
        UiLayoutAuditor.Kind.UNLABELED,
    )

    /** Material's own bottom-sheet drag handle (32x48dp touch area by design). */
    private fun isAllowed(issue: UiLayoutAuditor.Issue) =
        issue.kind == UiLayoutAuditor.Kind.SMALL_TARGET && issue.element.startsWith("\"Drag handle\"")

    private var checkedElements = 0

    private fun report(screen: String, issues: Collection<UiLayoutAuditor.Issue>) {
        val dir = File(if (File("app/build").exists()) "app/build/reports/ui-audit" else "build/reports/ui-audit")
        dir.mkdirs()
        val file = File(dir, "${javaClass.simpleName}.txt")
        file.appendText(
            buildString {
                append("== $screen @ $viewport: ${issues.size} finding(s), $checkedElements element checks\n")
                issues.forEach { append("   ").append(it).append('\n') }
            },
        )
        val failing = issues.filter { it.kind in failOn && !isAllowed(it) }
        if (failing.isNotEmpty()) {
            fail("$screen @ $viewport has layout defects:\n" + failing.joinToString("\n") { "  $it" })
        }
    }

    private fun auditNow(screen: String) {
        val issues = UiLayoutAuditor.audit(composeRule)
        checkedElements = UiLayoutAuditor.lastCheckedCount
        report(screen, issues)
    }

    /** Scrolls a lazy list item by item so rows that start off-screen are audited too. */
    private fun auditScrollingList(screen: String) {
        val all = LinkedHashSet<UiLayoutAuditor.Issue>()
        all += UiLayoutAuditor.audit(composeRule)
        checkedElements = UiLayoutAuditor.lastCheckedCount
        val lists = composeRule.onAllNodes(hasScrollToIndexAction(), useUnmergedTree = true).fetchSemanticsNodes()
        lists.forEachIndexed { listIndex, node ->
            val rows = node.config.getOrNull(SemanticsProperties.CollectionInfo)?.rowCount ?: 0
            for (i in 0 until rows.coerceAtMost(120)) {
                runCatching {
                    composeRule.onAllNodes(hasScrollToIndexAction(), useUnmergedTree = true)[listIndex]
                        .performScrollToIndex(i)
                }
                all += UiLayoutAuditor.audit(composeRule)
                checkedElements += UiLayoutAuditor.lastCheckedCount
            }
        }
        report(screen, all)
    }

    // ----- full app -----

    @Test fun tabFavorites() { renderApp { it.selectTab(PhoneTab.FAVORITES) }; auditScrollingList("Favorites tab") }

    @Test fun tabRecents() { renderApp { it.selectTab(PhoneTab.RECENTS) }; auditScrollingList("Recents tab") }

    @Test fun tabContacts() { renderApp { it.selectTab(PhoneTab.CONTACTS) }; auditScrollingList("Contacts tab") }

    @Test fun tabVoicemail() { renderApp { it.selectTab(PhoneTab.VOICEMAIL) }; auditNow("Voicemail tab") }

    @Test fun dialpadWithMatches() {
        renderApp { it.openDialpad("9820011") }
        auditNow("Dialpad with matches")
    }

    @Test fun settingsAllSections() {
        renderApp { it.openSubDestination(SubDestination.SETTINGS) }
        auditScrollingList("Settings")
    }

    @Test fun blockedNumbers() {
        renderApp { it.openSubDestination(SubDestination.BLOCKED_NUMBERS) }
        auditScrollingList("Blocked numbers")
    }

    @Test fun callInsights() {
        renderApp { it.openSubDestination(SubDestination.CALL_INSIGHTS) }
        auditScrollingList("Call insights")
    }

    @Test fun callHistory() {
        renderApp { it.openSubDestination(SubDestination.CALL_HISTORY) }
        auditScrollingList("Call history")
    }

    @Test fun searchResults() {
        renderApp { it.setSearchQuery("a") }
        auditScrollingList("Search results")
    }

    @Test
    fun contactDetails() {
        val contact = PhoneContact(
            id = 1L,
            displayName = longName,
            phones = listOf(
                ContactPhone("+447946095812", "Work mobile (office)", isDefault = true),
                ContactPhone("+919820011223", "Home"),
                ContactPhone("+12025550147", "Other"),
            ),
            isFavorite = true,
            email = "very.long.email.address.for.testing@example-company-domain.co.in",
            notes = longNote,
            postalAddress = "Flat 1204, Tower B, Lodha Bellissimo, N. M. Joshi Marg, Mahalaxmi, Mumbai 400011",
            birthday = "1990-12-05",
        )
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                com.myphone.dialer.ui.tabs.ContactDetailSheet(
                    contact = contact,
                    recentCalls = stressRecents().map { it.primaryEntry },
                    isBlocked = false,
                    onDismiss = {},
                    onToggleFavorite = {},
                    onCallNumber = {},
                    onMessageNumber = {},
                    onEdit = {},
                    onBlockOrUnblock = {},
                    onDelete = {},
                    onSetDefaultNumber = {},
                    onClearDefaultNumber = {},
                )
            }
        }
        auditScrollingList("Contact details")
    }

    // ----- components with worst-case content -----

    private fun stressRecents(): List<GroupedCallLogItem> {
        val now = System.currentTimeMillis()
        fun entry(id: Long, number: String, name: String?, type: CallDirectionType, minutesAgo: Long) = CallLogEntry(
            id = id,
            number = number,
            cachedName = name,
            type = type,
            timestampMillis = now - minutesAgo * 60_000L,
            durationSeconds = 3_725L,
            numberLabel = "Work mobile (office)",
            isKnownContact = name != null,
            simLabel = "Jio 4G VoLTE",
            note = longNote,
            blockReasonLabel = if (type == CallDirectionType.BLOCKED) "Blocked by spam pattern +91140*" else null,
            spamVerdict = if (type == CallDirectionType.BLOCKED) SpamVerdict.HIGH_CONFIDENCE_SPAM else SpamVerdict.NONE,
            spamCategory = if (type == CallDirectionType.BLOCKED) SpamCategory.TELEMARKETER else SpamCategory.NONE,
        )
        val entries = listOf(
            entry(1, "+447946095812", longName, CallDirectionType.INCOMING, 2),
            entry(2, "+911408889999", null, CallDirectionType.BLOCKED, 5),
            entry(3, "+919820011223", hindiName, CallDirectionType.MISSED, 9),
            entry(4, "+12025550147", null, CallDirectionType.OUTGOING, 60),
        )
        return entries.map {
            GroupedCallLogItem(primaryEntry = it, entries = listOf(it, it), count = 12, dayBucket = DayBucket.TODAY)
        }
    }

    @Test
    fun recentsWorstCase() {
        val recents = stressRecents()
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
                        contacts = listOf(
                            PhoneContact(
                                id = 1L,
                                displayName = longName,
                                phones = listOf(ContactPhone("+447946095812", "Mobile")),
                                isFavorite = true,
                                birthday = "1990-12-05",
                            ),
                        ),
                        defaultCountryIso = "IN",
                        isDeliveryPassActive = true,
                        deliveryPassRemainingMinutes = 1_439,
                        occasionToday = LocalDate.of(2026, 12, 5),
                    )
                }
            }
        }
        auditScrollingList("Recents (worst case)")
    }

    private fun managedCall(state: Int) = ManagedCallUi(
        id = "c1",
        number = "+447946095812",
        displayName = longName,
        state = state,
        connectTimeMillis = System.currentTimeMillis() - 3_725_000L,
        isHoldable = true,
        isConference = false,
        verificationStatus = Connection.VERIFICATION_STATUS_PASSED,
    )

    @Test
    fun inCallIncoming() {
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                InCallScreen(
                    state = InCallUiState(
                        primaryCall = managedCall(Call.STATE_RINGING),
                        busyDeclineMessage = "In a meeting until 4:30 PM — I'll call you right back.",
                        nextMeetingWarning = "Next: Quarterly board review in 6m",
                    ),
                    quickResponses = listOf(longNote, "Can't talk now. What's up?", "I'll call you right back."),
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
                    isVipCaller = true,
                    isDeliveryPassActive = true,
                    onDeclineAndRemind = { _, _, _ -> },
                )
            }
        }
        auditNow("In-call (incoming)")
    }

    @Test
    fun inCallActiveWithSecondCall() {
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                InCallScreen(
                    state = InCallUiState(
                        primaryCall = managedCall(Call.STATE_ACTIVE),
                        secondaryCall = managedCall(Call.STATE_HOLDING).copy(id = "c2", displayName = hindiName),
                        elapsedSeconds = 3_725L,
                        nextMeetingWarning = "Next: Quarterly board review in 6m",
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
                    currentNote = longNote,
                    // Every in-call notice at once: "Hang up in…" countdown, on-hold reminder, low battery.
                    scheduledHangUpAtMillis = System.currentTimeMillis() + 272_000L,
                    onScheduleHangUp = {},
                    holdReminder = HoldReminder(callId = "c2", heldSinceMillis = System.currentTimeMillis() - 134_000L),
                    lowBatteryHelperEnabled = true,
                    onSendLowBatteryText = { _, _ -> },
                    batteryStatusOverride = BatteryStatus(percent = 4, isCharging = false),
                )
            }
        }
        auditNow("In-call (active + held call)")
    }

    private fun voiceNoteOverlay(phase: UnansweredNoteFlowPhase) {
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                UnansweredCallNoteOverlay(
                    prompt = UnansweredOutgoingNotePrompt(
                        sessionId = "audit-voice",
                        number = "+447946095812",
                        displayName = longName,
                        callStartedAtMillis = System.currentTimeMillis() - 60_000L,
                        endedAtMillis = System.currentTimeMillis() - 30_000L,
                        simLabel = "Jio 5G",
                    ),
                    phase = phase,
                    draftText = longNote,
                    sendSms = true,
                    sendWhatsApp = false,
                    defaultCountryIso = "IN",
                    onDraftTextChange = {},
                    onSendSmsChange = {},
                    onSendWhatsAppChange = {},
                    onTapSendNotePill = {},
                    onRedictate = {},
                    onProceedToChannels = {},
                    onBackToEdit = {},
                    onConfirmSend = {},
                    onCancelAll = {},
                    voiceMessage = if (phase == UnansweredNoteFlowPhase.RECORDING) null else VoiceMessageDraft(118),
                    recordingSeconds = 97,
                    recordingLevel = 0.7f,
                    audioRoute = VoiceMessageSender.AudioRoute.WHATSAPP,
                )
            }
        }
    }

    @Test
    fun voiceNoteRecording() {
        voiceNoteOverlay(UnansweredNoteFlowPhase.RECORDING)
        auditNow("Voice note (recording)")
    }

    @Test
    fun voiceNoteReview() {
        voiceNoteOverlay(UnansweredNoteFlowPhase.EDIT_NOTE)
        auditNow("Voice note (review)")
    }

    @Test
    fun voiceNoteWhatsAppStep2() {
        voiceNoteOverlay(UnansweredNoteFlowPhase.WHATSAPP_RECORDING_STEP)
        auditNow("Voice note (WhatsApp step 2)")
    }

    @Test
    fun voiceNoteChannels() {
        voiceNoteOverlay(UnansweredNoteFlowPhase.CHOOSE_CHANNEL)
        auditNow("Voice note (send options)")
    }

    @Test
    fun recentsBatchTextDialog() {
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                com.myphone.dialer.ui.tabs.BatchTextDialog(
                    recipientCount = 12,
                    quickResponses = listOf(longNote, "Can't talk now. What's up?", "I'll call you right back."),
                    onSend = {},
                    onDismiss = {},
                )
            }
        }
        auditNow("Recents batch text dialog")
    }

    @Test
    fun recentsSelectionBar() {
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                com.myphone.dialer.ui.tabs.RecentsSelectionBar(
                    selectedCount = 128,
                    onTextSelected = {},
                    onSelectAll = {},
                    onClear = {},
                )
            }
        }
        auditNow("Recents selection bar")
    }

    @Test
    fun simToolbox() {
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                com.myphone.dialer.ui.components.SimToolboxDialog(
                    sims = listOf(
                        com.myphone.dialer.telecom.SimInfo(1, "SIM 1", "Jio True 5G Unlimited Plan Network", 0, "+919820011223"),
                        com.myphone.dialer.telecom.SimInfo(2, "SIM 2", "Unknown Net", 1),
                    ),
                    hasPhoneStatePermission = true,
                    codeFor = { sim, check -> com.myphone.dialer.domain.sim.SimUssdCodes.defaultsFor(sim.carrierName)[check].orEmpty() },
                    running = emptySet(),
                    results = mapOf(1 to com.myphone.dialer.ui.components.SimCheckResult(true, longNote)),
                    onRun = { _, _ -> },
                    onSaveCodes = { _, _ -> },
                    onRequestPermission = {},
                    onDismiss = {},
                )
            }
        }
        auditNow("SIM toolbox")
    }

    @Test
    fun callQueueOutcome() {
        val queue = com.myphone.dialer.domain.telecom.CallQueueReducer.start(
            "Missed calls from this morning",
            listOf("+447946095812" to longName, "+919820011223" to hindiName),
        )!!
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                com.myphone.dialer.ui.components.CallQueueBanner(
                    state = com.myphone.dialer.domain.telecom.CallQueueReducer.markCalledAwaitingOutcome(queue)!!,
                    onCallNext = {},
                    onSkip = {},
                    onRemindOneHour = {},
                    onEndQueue = {},
                    onRecordOutcome = { _, _ -> },
                    onShareSummary = {},
                )
            }
        }
        auditNow("Call queue outcome")
    }

    @Test
    fun wrongNumberDialog() {
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                WrongNumberDialog(
                    typedNumber = "+91 98204 17329",
                    suggestion = WrongNumberCheck.Suggestion(contactName = longName, contactNumber = "+91 98204 17392"),
                    onCallSuggestion = {},
                    onCallTyped = {},
                    onDismiss = {},
                )
            }
        }
        auditNow("Wrong-number dialog")
    }

    @Test
    fun dialpadLongInput() {
        composeRule.setContent {
            var input by remember { mutableStateOf("+44207946095812345678901234567890") }
            MyPhoneTheme(dynamicColor = false) {
                DialpadSheet(
                    input = input,
                    t9Matches = emptyList(),
                    tonesEnabled = false,
                    vibrateEnabled = false,
                    voicemailNumber = "+919810000000",
                    onDigitClick = { input += it },
                    onBackspace = { input = input.dropLast(1) },
                    onClearAll = { input = "" },
                    onCall = {},
                    onCreateContact = {},
                    onDismiss = {},
                )
            }
        }
        auditNow("Dialpad (very long number)")
    }

    @Test
    fun callNoteWithPhotos() {
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                com.myphone.dialer.ui.tabs.CallNoteEditDialog(
                    initialNote = longNote,
                    onDismiss = {},
                    onSave = {},
                    onDelete = {},
                    photoNumber = "+919820011223",
                    photoCallTimestampMillis = 1_765_000_000_000L,
                )
            }
        }
        auditNow("Call note with photos")
    }

    @Test
    fun autoBackupSetup() {
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                com.myphone.dialer.ui.components.AutoBackupDialog(onDismiss = {})
            }
        }
        auditNow("Automatic backup setup")
    }

    @Test
    fun chooseNumberDialog() {
        val contact = PhoneContact(
            id = 1L,
            displayName = longName,
            phones = listOf(
                ContactPhone("+447946095812", "Work mobile (office)"),
                ContactPhone("+919820011223", "Home"),
                ContactPhone("+12025550147", "Other"),
                ContactPhone("+912226001234", "Assistant (front desk, extension 4471)"),
            ),
        )
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                com.myphone.dialer.ui.components.ChooseNumberDialog(contact = contact, onCall = { _, _ -> }, onDismiss = {})
            }
        }
        auditNow("Choose number")
    }

    @Test
    fun noSignalDialog() {
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                com.myphone.dialer.ui.components.NoSignalCallDialog(
                    callee = longName,
                    onCallAnyway = {},
                    onWhatsApp = {},
                    onMeet = {},
                    onDontAskAgain = {},
                    onDismiss = {},
                )
            }
        }
        auditNow("No signal dialog")
    }

    @Test
    fun contactPhotoPicker() {
        val people = listOf(
            com.myphone.dialer.data.PhoneContact(1, longName, listOf(com.myphone.dialer.data.ContactPhone("+447946095812"))),
            com.myphone.dialer.data.PhoneContact(2, hindiName, listOf(com.myphone.dialer.data.ContactPhone("+919820011223"))),
        )
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                com.myphone.dialer.ui.components.ContactPhotoPickDialog(
                    photo = java.io.File("/nonexistent.jpg"),
                    contacts = people,
                    onPick = {},
                    onDismiss = {},
                )
            }
        }
        auditNow("Contact photo picker")
    }

    @Test
    fun sendToContactDialog() {
        val people = listOf(
            com.myphone.dialer.data.PhoneContact(1, longName, listOf(com.myphone.dialer.data.ContactPhone("+447946095812"))),
            com.myphone.dialer.data.PhoneContact(2, hindiName, listOf(com.myphone.dialer.data.ContactPhone("+919820011223"))),
        )
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                com.myphone.dialer.ui.components.SendToContactDialog(
                    text = longNote,
                    contacts = people,
                    onSendSms = {},
                    onSendWhatsApp = {},
                    onDismiss = {},
                )
            }
        }
        auditNow("Send to contact")
    }

    @Test
    fun runningLate() {
        val people = listOf(
            com.myphone.dialer.data.PhoneContact(1, longName, listOf(com.myphone.dialer.data.ContactPhone("+447946095812"))),
            com.myphone.dialer.data.PhoneContact(2, hindiName, listOf(com.myphone.dialer.data.ContactPhone("+919820011223"))),
        )
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                androidx.compose.foundation.layout.Column {
                    com.myphone.dialer.ui.components.RunningLateBanner(
                        title = "Quarterly planning review with the regional sales leadership team",
                        timeLabel = "4:30 PM",
                        onTellThem = {},
                        onDismiss = {},
                    )
                }
                com.myphone.dialer.ui.components.RunningLateDialog(
                    meetingTitle = "Quarterly planning review with the regional sales leadership team",
                    recipients = people,
                    onSend = { _, _ -> },
                    onDismiss = {},
                )
            }
        }
        auditNow("Running late")
    }

    @Suppress("unused")
    private val anyNode = SemanticsMatcher("any") { true }
}
