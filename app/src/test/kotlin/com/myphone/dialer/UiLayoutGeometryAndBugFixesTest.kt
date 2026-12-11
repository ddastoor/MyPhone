package com.myphone.dialer

import android.Manifest
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.CallLog
import android.telecom.Call
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.myphone.dialer.data.BlockedNumbersRepository
import com.myphone.dialer.data.CalendarEventSnapshot
import com.myphone.dialer.data.CalendarRepository
import com.myphone.dialer.data.CallLogRepository
import com.myphone.dialer.data.ContactsRepository
import com.myphone.dialer.data.IvrShortcut
import com.myphone.dialer.data.TalkingPointItem
import com.myphone.dialer.data.ThemeMode
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.calllog.CallContextSummary
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.telecom.AudioRouteOption
import com.myphone.dialer.telecom.InCallUiState
import com.myphone.dialer.telecom.ManagedCallUi
import com.myphone.dialer.telecom.UnansweredOutgoingNotePrompt
import com.myphone.dialer.ui.incall.InCallScreen
import com.myphone.dialer.ui.incall.UnansweredCallNoteOverlay
import com.myphone.dialer.ui.incall.UnansweredNoteFlowPhase
import com.myphone.dialer.ui.theme.MyPhoneTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
class UiLayoutGeometryAndBugFixesTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: MyPhoneApplication

    @Before
    fun setUp() {
        app = RuntimeEnvironment.getApplication() as MyPhoneApplication
    }

    private fun auditPngPath(fileName: String): String {
        val dir = if (File("app/src/test").exists()) {
            File("app/src/test/screenshots")
        } else {
            File("src/test/screenshots")
        }
        dir.mkdirs()
        return File(dir, fileName).path
    }

    // -------------------------------------------------------------------------
    // Bug #1: Recents entry must disappear in ONE delete (never require 2 deletes)
    // -------------------------------------------------------------------------

    @Test
    fun recentsDelete_removesBothOsCallLogAndDeduplicatedLocalTwinInSingleTap() {
        val fakeCallLog = FakeCallLogProvider()
        Robolectric.buildContentProvider(FakeCallLogProvider::class.java)
            .create(CallLog.AUTHORITY)
        CallLogProviderHolder.active = fakeCallLog
        Shadows.shadowOf(app).grantPermissions(
            Manifest.permission.READ_CALL_LOG,
            Manifest.permission.WRITE_CALL_LOG,
        )

        val dbHelper = AppDatabaseHelper(app)
        dbHelper.writableDatabase.delete(AppDatabaseHelper.TABLE_LOCAL_CALL_LOGS, null, null)
        val contactsRepo = ContactsRepository(app, dbHelper)
        val blockedRepo = BlockedNumbersRepository(app, dbHelper, app.container.settingsRepository)
        val repo = CallLogRepository(
            context = app,
            dbHelper = dbHelper,
            contactsRepository = contactsRepo,
            blockedNumbersRepository = blockedRepo,
        )

        try {
            val baseTime = System.currentTimeMillis() - 60_000L
            // Simulate real-world Android Telecom call: OS writes CallLog.Calls row AND MyPhone writes local_call_logs twin 2s apart
            fakeCallLog.addRow(
                id = 501L,
                number = "+919821807071",
                name = "Dad",
                type = CallLog.Calls.OUTGOING_TYPE,
                dateMillis = baseTime + 2_000L,
                durationSec = 75L,
            )
            repo.recordCompletedCall(
                number = "+919821807071",
                type = CallDirectionType.OUTGOING,
                durationSeconds = 75L,
                timestampMillis = baseTime,
                simLabel = "Jio",
            )

            // Deduplicated list shows exactly 1 entry (the OS row)
            val beforeDelete = repo.callLogsFlow.value
            assertEquals(1, beforeDelete.size)
            assertEquals(501L, beforeDelete.first().id)
            assertFalse(beforeDelete.first().isLocalOnly)

            // Delete ONCE -> must delete BOTH the OS row AND the hidden local_call_logs twin!
            repo.deleteEntry(beforeDelete.first())

            val afterSingleDelete = repo.callLogsFlow.value
            assertTrue(
                "Expected call to vanish after ONE delete, but found: $afterSingleDelete",
                afterSingleDelete.isEmpty(),
            )
            assertEquals(0, fakeCallLog.rows.size)
        } finally {
            CallLogProviderHolder.active = null
        }
    }

    // -------------------------------------------------------------------------
    // Bug #2: InCallScreen with Context Card + many Talking Points must scroll
    // cleanly and NEVER squish or clip the Red Hang-Up button or action buttons
    // -------------------------------------------------------------------------

    private fun buildHeavyInCallState(): Pair<InCallUiState, List<TalkingPointItem>> {
        val state = InCallUiState(
            primaryCall = ManagedCallUi(
                id = "call-heavy-1",
                number = "+919892046247",
                displayName = "Khushnaz",
                state = Call.STATE_DIALING,
                connectTimeMillis = 0L,
                isHoldable = true,
                isConference = false,
                verificationStatus = android.telecom.Connection.VERIFICATION_STATUS_NOT_VERIFIED,
                simLabel = "Jio",
            ),
            audioRoute = AudioRouteOption.EARPIECE,
            canAddCall = true,
            callContext = CallContextSummary(
                latestNoteText = "hi Siri your dad is saying something about booking for the 26 by train which I then need to confirm",
                lastCallSummary = "Outgoing · Dec 9, 11:34 PM (37s)",
                calendarContext = "Today 1:41 PM • Call: Khushnaz",
            ),
        )
        val talkingPoints = (1..8).map { idx ->
            TalkingPointItem(
                id = idx.toLong(),
                phoneKey = "+919892046247",
                text = "Talking point #$idx — discuss train booking & return schedule",
                checked = idx == 1,
                createdAtMillis = 1_765_000_000_000L + idx * 1000L,
            )
        }
        return state to talkingPoints
    }

    private fun assertInCallGeometryUnclipped(
        captureFileName: String?,
        fontScale: Float = 1.0f,
        themeMode: ThemeMode = ThemeMode.LIGHT,
    ) {
        val (state, talkingPoints) = buildHeavyInCallState()
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(baseDensity.density, fontScale = fontScale),
            ) {
                MyPhoneTheme(themeMode = themeMode, dynamicColor = false) {
                    InCallScreen(
                        state = state,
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
                        callContext = state.callContext,
                        talkingPoints = talkingPoints,
                        onToggleTalkingPoint = { _, _ -> },
                        onAddTalkingPoint = {},
                        isVipCaller = true,
                        ivrShortcuts = listOf(
                            IvrShortcut(1L, "+919892046247", "Main Menu", "1"),
                        ),
                    )
                }
            }
        }

        val rootBounds = composeRule.onRoot().getBoundsInRoot()
        val endCallBounds = composeRule
            .onNodeWithTag("incall_end_call_button")
            .assertIsDisplayed()
            .getBoundsInRoot()
        val endCallUnclipped = composeRule
            .onNodeWithTag("incall_end_call_button")
            .getUnclippedBoundsInRoot()

        val endHeight = endCallBounds.bottom - endCallBounds.top
        val endWidth = endCallBounds.right - endCallBounds.left
        val unclippedHeight = endCallUnclipped.bottom - endCallUnclipped.top

        assertTrue(
            "Red Hang-Up button must NEVER be squished or clipped (visibleHeight=$endHeight, unclipped=$unclippedHeight)",
            endHeight >= 60.dp && endWidth >= 80.dp && (unclippedHeight - endHeight) <= 2.dp,
        )
        assertTrue(
            "Red Hang-Up button bottom (${endCallBounds.bottom}) must stay inside screen (${rootBounds.bottom})",
            endCallBounds.bottom <= rootBounds.bottom + 1.dp,
        )

        // All primary call controls remain full-size and unclipped
        listOf("incall_action_mute", "incall_action_keypad", "incall_action_audio", "incall_action_hold").forEach { tag ->
            val bounds = composeRule.onNodeWithTag(tag).assertIsDisplayed().getBoundsInRoot()
            assertTrue("$tag must remain visible above Hang-Up", bounds.bottom <= endCallBounds.top)
            assertTrue("$tag height must not collapse (${bounds.bottom - bounds.top})", (bounds.bottom - bounds.top) >= 48.dp)
        }

        // Capture visual screenshot BEFORE scrolling so we can inspect initial render
        if (captureFileName != null) {
            composeRule.onRoot().captureRoboImage(auditPngPath(captureFileName))
        }

        // All 8 talking points are reachable via scrolling (no hidden 5-item cap!)
        composeRule.onNodeWithTag("incall_talking_point_8").performScrollTo().assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
    fun inCallScreen_heavyTalkingPoints_tallPhone_pinsFullHangUpButtonAndScrollsAllPoints() {
        assertInCallGeometryUnclipped("incall_heavy_talking_points_411x914.png")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h640dp-xhdpi")
    fun inCallScreen_heavyTalkingPoints_compactPhone_pinsFullHangUpButtonAndScrollsAllPoints() {
        assertInCallGeometryUnclipped("incall_heavy_talking_points_360x640.png")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w384dp-h854dp-xxhdpi")
    fun inCallScreen_heavyTalkingPoints_largeFont130_pinsFullHangUpButtonAndScrollsAllPoints() {
        assertInCallGeometryUnclipped("incall_heavy_talking_points_font130.png", fontScale = 1.3f)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
    fun inCallScreen_heavyTalkingPoints_darkTheme_pinsFullHangUpButtonAndScrollsAllPoints() {
        assertInCallGeometryUnclipped(
            "incall_heavy_talking_points_dark_411x914.png",
            themeMode = ThemeMode.DARK,
        )
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
    fun editNoteDialog_visualAuditCapture_showsHorizontalRedictateAndLanguageChip() {
        // The note prefix shows the call time in the device time zone; the golden images were recorded
        // in India Standard Time, so pin it to keep the screenshot identical on UTC CI machines.
        val previousTimeZone = java.util.TimeZone.getDefault()
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Asia/Kolkata"))
        try {
            val prompt = UnansweredOutgoingNotePrompt(
                sessionId = "s-audit",
                number = "+919892046247",
                displayName = "Khushnaz",
                callStartedAtMillis = 1_765_258_260_000L,
                endedAtMillis = 1_765_258_266_000L,
                disconnectCauseCode = android.telecom.DisconnectCause.MISSED,
            )
            composeRule.setContent {
                MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                    UnansweredCallNoteOverlay(
                        prompt = prompt,
                        phase = UnansweredNoteFlowPhase.EDIT_NOTE,
                        draftText = "hello hello this is good this is good this is good this is good this is great I want you to listen carefully",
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
                        voiceDictationLanguageTag = "en-IN",
                        onSelectVoiceDictationLanguage = {},
                    )
                }
            }
            val redictateBounds = composeRule
                .onNodeWithTag("unanswered_note_redictate_button")
                .assertIsDisplayed()
                .getBoundsInRoot()
            assertTrue(
                "Re-dictate must be horizontal (${redictateBounds.right - redictateBounds.left} x ${redictateBounds.bottom - redictateBounds.top})",
                (redictateBounds.right - redictateBounds.left) > (redictateBounds.bottom - redictateBounds.top) * 2f,
            )
            composeRule.onNode(androidx.compose.ui.test.isDialog()).captureRoboImage(
                auditPngPath("edit_note_dialog_411x914.png"),
            )
    
        } finally {
            java.util.TimeZone.setDefault(previousTimeZone)
        }
}

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h640dp-xhdpi")
    fun editNoteDialog_compactAndLargeFont_keepsHorizontalRedictateAndActionsUnclipped() {
        // The note prefix shows the call time in the device time zone; the golden images were recorded
        // in India Standard Time, so pin it to keep the screenshot identical on UTC CI machines.
        val previousTimeZone = java.util.TimeZone.getDefault()
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Asia/Kolkata"))
        try {
            val prompt = UnansweredOutgoingNotePrompt(
                sessionId = "s-audit-compact",
                number = "+919892046247",
                displayName = "Khushnaz",
                callStartedAtMillis = 1_765_258_260_000L,
                endedAtMillis = 1_765_258_266_000L,
                disconnectCauseCode = android.telecom.DisconnectCause.MISSED,
            )
            composeRule.setContent {
                val baseDensity = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides Density(baseDensity.density, fontScale = 1.3f),
                ) {
                    MyPhoneTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                        UnansweredCallNoteOverlay(
                            prompt = prompt,
                            phase = UnansweredNoteFlowPhase.EDIT_NOTE,
                            draftText = "hello hello this is good this is good this is good this is good this is great I want you to listen carefully",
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
                            voiceDictationLanguageTag = "en-IN",
                            onSelectVoiceDictationLanguage = {},
                        )
                    }
                }
            }
            val redictateBounds = composeRule
                .onNodeWithTag("unanswered_note_redictate_button")
                .assertIsDisplayed()
                .getBoundsInRoot()
            assertTrue(
                "Re-dictate must stay horizontal on compact 1.3x font (${redictateBounds.right - redictateBounds.left} x ${redictateBounds.bottom - redictateBounds.top})",
                (redictateBounds.right - redictateBounds.left) > (redictateBounds.bottom - redictateBounds.top) * 1.5f,
            )
            composeRule.onNodeWithTag("unanswered_note_edit_next").assertIsDisplayed()
            composeRule.onNodeWithTag("unanswered_note_edit_cancel").assertIsDisplayed()
            composeRule.onNode(androidx.compose.ui.test.isDialog()).captureRoboImage(
                auditPngPath("edit_note_dialog_compact_font130.png"),
            )
    
        } finally {
            java.util.TimeZone.setDefault(previousTimeZone)
        }
}

    // -------------------------------------------------------------------------
    // Bug #3: Calendar strict matching ("Jimmy Dad" must NEVER show for "Dad")
    //         + Settings toggle to hide calendar chips on In-Call screen
    // -------------------------------------------------------------------------

    @Test
    fun calendarMatcher_neverShowsJimmyDadForDad_andOnlyMatchesExactContact() {
        val now = 1_765_340_000_000L
        val jimmyDadEvent = CalendarEventSnapshot(
            eventId = 1L,
            title = "Call: Jimmy Dad",
            beginMillis = now + 3_600_000L,
            endMillis = now + 5_400_000L,
        )
        val dadsDoctorEvent = CalendarEventSnapshot(
            eventId = 2L,
            title = "Dad's Doctor Appointment",
            beginMillis = now + 7_200_000L,
            endMillis = now + 9_000_000L,
        )
        val exactDadEvent = CalendarEventSnapshot(
            eventId = 3L,
            title = "Call: Dad",
            beginMillis = now + 10_800_000L,
            endMillis = now + 12_600_000L,
        )
        val attendeeEvent = CalendarEventSnapshot(
            eventId = 4L,
            title = "Quarterly Review",
            beginMillis = now + 14_400_000L,
            endMillis = now + 16_200_000L,
            attendeeNames = listOf("Jimmy Dad"),
            attendeeEmails = listOf("jimmy.dad@example.com"),
        )

        // Calling "Dad" must NEVER match "Call: Jimmy Dad", "Dad's Doctor", or attendee "Jimmy Dad"!
        assertNull(
            CalendarRepository.findMatchingCallerEvent(
                events = listOf(jimmyDadEvent, dadsDoctorEvent, attendeeEvent),
                callerName = "Dad",
                callerNumber = "+919821807071",
                callerEmail = null,
                nowMillis = now,
            ),
        )

        // Calling "Jimmy Dad" DOES match "Call: Jimmy Dad"
        val matchedJimmy = CalendarRepository.findMatchingCallerEvent(
            events = listOf(jimmyDadEvent, exactDadEvent),
            callerName = "Jimmy Dad",
            callerNumber = "+919800009999",
            callerEmail = null,
            nowMillis = now,
        )
        assertEquals(1L, matchedJimmy?.eventId)

        // Calling "Dad" DOES match exact "Call: Dad"
        val matchedDad = CalendarRepository.findMatchingCallerEvent(
            events = listOf(jimmyDadEvent, exactDadEvent),
            callerName = "Dad",
            callerNumber = "+919821807071",
            callerEmail = null,
            nowMillis = now,
        )
        assertEquals(3L, matchedDad?.eventId)

        // Exact attendee email matches even when title doesn't mention name
        val matchedByEmail = CalendarRepository.findMatchingCallerEvent(
            events = listOf(attendeeEvent),
            callerName = "Jimmy",
            callerNumber = "+919800009999",
            callerEmail = "jimmy.dad@example.com",
            nowMillis = now,
        )
        assertEquals(4L, matchedByEmail?.eventId)
    }

    @Test
    fun showCalendarContextOnInCall_settingPersistsAndRoundTripsThroughVault() = runBlocking {
        val settingsRepo = app.container.settingsRepository
        val vaultRepo = app.container.vaultBackupRepository
        try {
            assertTrue(settingsRepo.readSnapshotBlocking().showCalendarContextOnInCall)
            settingsRepo.setShowCalendarContextOnInCall(false)
            assertFalse(settingsRepo.readSnapshotBlocking().showCalendarContextOnInCall)

            val json = vaultRepo.exportVaultJson()
            settingsRepo.setShowCalendarContextOnInCall(true)
            vaultRepo.importVaultJson(json)
            assertFalse(settingsRepo.readSnapshotBlocking().showCalendarContextOnInCall)
        } finally {
            settingsRepo.setShowCalendarContextOnInCall(true)
        }
    }

    // -------------------------------------------------------------------------
    // Lightweight in-memory CallLog.Calls provider for dual-store delete tests
    // -------------------------------------------------------------------------

    private object CallLogProviderHolder {
        var active: FakeCallLogProvider? = null
    }

    class FakeCallLogProvider : ContentProvider() {
        data class Row(
            val id: Long,
            val number: String,
            val name: String?,
            val type: Int,
            val dateMillis: Long,
            val durationSec: Long,
        )

        val rows = mutableListOf<Row>()

        fun addRow(id: Long, number: String, name: String?, type: Int, dateMillis: Long, durationSec: Long) {
            rows.add(Row(id, number, name, type, dateMillis, durationSec))
        }

        override fun onCreate(): Boolean = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor {
            val delegate = CallLogProviderHolder.active ?: this
            val cols = projection ?: arrayOf(
                CallLog.Calls._ID,
                CallLog.Calls.NUMBER,
                CallLog.Calls.CACHED_NAME,
                CallLog.Calls.TYPE,
                CallLog.Calls.DATE,
                CallLog.Calls.DURATION,
                CallLog.Calls.CACHED_NUMBER_LABEL,
                CallLog.Calls.GEOCODED_LOCATION,
                CallLog.Calls.CACHED_PHOTO_URI,
                CallLog.Calls.PHONE_ACCOUNT_ID,
                CallLog.Calls.PHONE_ACCOUNT_COMPONENT_NAME,
            )
            return MatrixCursor(cols).apply {
                delegate.rows.forEach { row ->
                    addRow(
                        cols.map<String, Any?> { col ->
                            when (col) {
                                CallLog.Calls._ID -> row.id
                                CallLog.Calls.NUMBER -> row.number
                                CallLog.Calls.CACHED_NAME -> row.name
                                CallLog.Calls.TYPE -> row.type
                                CallLog.Calls.DATE -> row.dateMillis
                                CallLog.Calls.DURATION -> row.durationSec
                                else -> null
                            }
                        }.toTypedArray(),
                    )
                }
            }
        }

        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
            val delegate = CallLogProviderHolder.active ?: this
            val targetId = selectionArgs?.firstOrNull()?.toLongOrNull() ?: return 0
            val before = delegate.rows.size
            delegate.rows.removeAll { it.id == targetId }
            return before - delegate.rows.size
        }

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = uri
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    }
}
