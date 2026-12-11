package com.myphone.dialer.ui

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Looper
import android.telecom.Call
import android.view.View
import android.view.ViewGroup
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.LayoutInfo
import androidx.compose.ui.platform.InspectableValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.isDebugInspectorInfoEnabled
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextLayoutResult
import androidx.core.app.ActivityOptionsCompat
import androidx.core.view.WindowCompat
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.BuildConfig
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.R
import com.myphone.dialer.data.AddRuleResult
import com.myphone.dialer.data.AppSettings
import com.myphone.dialer.data.BlockedNumbersRepository
import com.myphone.dialer.data.SettingsRepository
import com.myphone.dialer.data.ThemeMode
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.blocking.BlockRule
import com.myphone.dialer.domain.blocking.CallBlockingEvaluator
import com.myphone.dialer.domain.blocking.IncomingCallContext
import com.myphone.dialer.domain.blocking.PatternValidationResult
import com.myphone.dialer.domain.blocking.WildcardPhoneMatcher
import com.myphone.dialer.telecom.AudioRouteOption
import com.myphone.dialer.telecom.CallManager
import com.myphone.dialer.telecom.InCallUiState
import com.myphone.dialer.telecom.ManagedCallUi
import com.myphone.dialer.telecom.SimAccountOption
import com.myphone.dialer.ui.blocking.BlockedNumbersScreen
import com.myphone.dialer.ui.dialpad.DialpadSheet
import com.myphone.dialer.ui.incall.InCallActivity
import com.myphone.dialer.ui.incall.InCallScreen
import com.myphone.dialer.ui.theme.CallEndRed
import com.myphone.dialer.ui.theme.GoogleBlueOnPrimaryContainerLight
import com.myphone.dialer.ui.theme.GoogleBluePrimaryContainerLight
import com.myphone.dialer.ui.theme.GoogleOnSurfaceDark
import com.myphone.dialer.ui.theme.GoogleSurfaceContainerLowLight
import com.myphone.dialer.ui.theme.GoogleSurfaceDark
import com.myphone.dialer.ui.theme.InCallBackgroundBottom
import com.myphone.dialer.ui.theme.InCallBackgroundMiddle
import com.myphone.dialer.ui.theme.InCallBackgroundTop
import com.myphone.dialer.ui.theme.InCallBannerContainer
import com.myphone.dialer.ui.theme.InCallButtonActiveContainer
import com.myphone.dialer.ui.theme.InCallButtonActiveContent
import com.myphone.dialer.ui.theme.InCallButtonContainer
import com.myphone.dialer.ui.theme.InCallKeypadKeyContainer
import com.myphone.dialer.ui.theme.InCallOnBackground
import com.myphone.dialer.ui.theme.InCallOnBackgroundSecondary
import com.myphone.dialer.ui.theme.InCallStatusAccent
import com.myphone.dialer.ui.theme.InCallSwipeAnswerTrackTint
import com.myphone.dialer.ui.theme.InCallSwipeDeclineTrackTint
import com.myphone.dialer.ui.theme.InCallSwipePuckContainer
import com.myphone.dialer.ui.theme.InCallSwipeTrackContainer
import com.myphone.dialer.ui.theme.MyPhoneTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import java.io.File
import kotlin.math.max
import kotlin.math.min

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
class ComposeUiScreensTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `BlockedNumbersScreen renders wildcard rules, toggles rule state, and updates live tester verdict`() {
        val valid = WildcardPhoneMatcher.validateAndNormalizePattern("1800*") as PatternValidationResult.Valid
        val rules = mutableStateListOf(
            BlockRule(
                id = 1L,
                rawPattern = "1800*",
                normalizedPattern = valid.normalizedPattern,
                kind = valid.kind,
                label = "Telemarketers",
                enabled = true,
            )
        )
        val settings = AppSettings()

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                BlockedNumbersScreen(
                    rules = rules,
                    blockedLogs = emptyList(),
                    settings = settings,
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
                    onToggleRule = { id, enabled ->
                        val idx = rules.indexOfFirst { it.id == id }
                        if (idx >= 0) rules[idx] = rules[idx].copy(enabled = enabled)
                    },
                    onDeleteRule = {},
                    onClearBlockedHistory = {},
                    onEvaluateTestNumber = { number, isSaved ->
                        CallBlockingEvaluator.evaluate(
                            context = IncomingCallContext(
                                rawHandle = number,
                                isSavedContact = isSaved,
                                defaultCountryIso = "US",
                            ),
                            rules = rules.toList(),
                            settings = settings.toBlockingSettings(),
                        )
                    },
                    onExportRulesToUri = { Result.success(0) },
                    onImportRulesFromUri = { Result.success(BlockedNumbersRepository.ImportResult(0, 0, 0)) },
                    onBack = {},
                )
            }
        }

        // Rule and wildcard badge appear on screen
        composeRule.onNodeWithText("1800*").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("WILDCARD").assertIsDisplayed()

        // Live tester evaluates matching vs non-matching numbers
        composeRule.onNodeWithText("Test a phone number").performScrollTo()
        composeRule.onNodeWithText("Test a phone number").performTextReplacement("+18005559999")
        composeRule.onNodeWithText("BLOCKED — wildcard pattern (1800*)").assertIsDisplayed()

        composeRule.onNodeWithText("Test a phone number").performTextReplacement("+14155550101")
        composeRule.onNodeWithText("ALLOWED — this call would ring normally").assertIsDisplayed()

        // Switch to Blocked calls tab and verify empty state
        composeRule.onNodeWithText("Blocked calls (0)").performClick()
        composeRule.onNodeWithText("No blocked calls recorded").assertIsDisplayed()
    }

    @Test
    fun `BlockedNumbersScreen exports and imports rules via SAF file pickers and handles errors`() {
        val context = RuntimeEnvironment.getApplication()
        val dbHelper = AppDatabaseHelper(context, dbName = "ui_file_test_${System.nanoTime()}.db")
        val dsFile = File(context.filesDir, "ui_file_settings_${System.nanoTime()}.preferences_pb")
        val exportFile = File(context.cacheDir, "ui_exported_rules_${System.nanoTime()}.json")
        val corruptFile = File(context.cacheDir, "ui_corrupt_rules_${System.nanoTime()}.json")
        try {
            val dataStore = PreferenceDataStoreFactory.create { dsFile }
            val settingsRepo = SettingsRepository(context, dataStore)
            val blockedRepo = BlockedNumbersRepository(context, dbHelper, settingsRepo)
            blockedRepo.addRule("1800*", "Toll free")
            blockedRepo.addRule("555????", "Local prefix")

            corruptFile.writeText("{not valid json")
            val launchedIntents = mutableListOf<Intent>()
            var nextResultCode = Activity.RESULT_OK
            var nextUri: Uri? = Uri.fromFile(exportFile)

            val fakeOwner = object : ActivityResultRegistryOwner {
                override val activityResultRegistry: ActivityResultRegistry = object : ActivityResultRegistry() {
                    override fun <I, O> onLaunch(
                        requestCode: Int,
                        contract: ActivityResultContract<I, O>,
                        input: I,
                        options: ActivityOptionsCompat?,
                    ) {
                        launchedIntents += contract.createIntent(context, input)
                        val dataIntent = nextUri?.let { Intent().setData(it) }
                        dispatchResult(requestCode, nextResultCode, dataIntent)
                    }
                }
            }

            composeRule.setContent {
                val rules by blockedRepo.rulesFlow.collectAsState()
                val settings by settingsRepo.settingsFlow.collectAsState(initial = AppSettings())
                CompositionLocalProvider(LocalActivityResultRegistryOwner provides fakeOwner) {
                    MyPhoneTheme(dynamicColor = false) {
                        BlockedNumbersScreen(
                            rules = rules,
                            blockedLogs = emptyList(),
                            settings = settings,
                            isDefaultDialer = true,
                            isCallScreeningHeld = true,
                            prefillPattern = null,
                            onConsumePrefillPattern = {},
                            onRequestDefaultDialer = {},
                            onRequestCallScreeningRole = {},
                            onToggleBlockUnknown = {},
                            onToggleAllowContactsBypass = {},
                            onAddRule = { p, l -> blockedRepo.addRule(p, l) },
                            onUpdateRule = { id, p, l, e -> blockedRepo.updateRule(id, p, l, e) },
                            onToggleRule = { id, e -> blockedRepo.setRuleEnabled(id, e) },
                            onDeleteRule = { id -> blockedRepo.deleteRule(id) },
                            onClearBlockedHistory = {},
                            onEvaluateTestNumber = { n, c -> blockedRepo.evaluateIncomingNumber(n, c) },
                            onExportRulesToUri = { uri -> blockedRepo.exportRulesToUri(context.contentResolver, uri) },
                            onImportRulesFromUri = { uri -> blockedRepo.importRulesFromUri(context.contentResolver, uri) },
                            onBack = {},
                        )
                    }
                }
            }

            // Pause autoAdvance so snackbars remain visible long enough to assert before auto-dismissing
            composeRule.mainClock.autoAdvance = false

            // 1. Export rules via SAF CreateDocument intent -> writes real JSON file
            nextResultCode = Activity.RESULT_OK
            nextUri = Uri.fromFile(exportFile)
            composeRule.onNodeWithContentDescription("Export rules to file").performClick()
            composeRule.mainClock.advanceTimeBy(250L)

            assertEquals(Intent.ACTION_CREATE_DOCUMENT, launchedIntents.last().action)
            assertEquals(
                BlockedNumbersRepository.DEFAULT_EXPORT_FILENAME,
                launchedIntents.last().getStringExtra(Intent.EXTRA_TITLE),
            )
            assertTrue(exportFile.exists() && exportFile.length() > 0L)
            composeRule.onNodeWithText("Exported 2 rules to file").assertIsDisplayed()
            composeRule.mainClock.advanceTimeBy(5_000L)

            // 2. Delete all rules then import them back via SAF OpenDocument intent
            composeRule.runOnIdle {
                blockedRepo.getRulesSnapshot().forEach { blockedRepo.deleteRule(it.id) }
            }
            composeRule.mainClock.advanceTimeBy(100L)
            composeRule.onNodeWithText("No blocking rules yet").performScrollTo().assertIsDisplayed()

            nextResultCode = Activity.RESULT_OK
            nextUri = Uri.fromFile(exportFile)
            composeRule.onNodeWithContentDescription("Import rules from file").performClick()
            composeRule.mainClock.advanceTimeBy(250L)

            assertEquals(Intent.ACTION_OPEN_DOCUMENT, launchedIntents.last().action)
            composeRule.onNodeWithText("Imported 2 rules (0 duplicates, 0 invalid)").assertIsDisplayed()
            composeRule.mainClock.advanceTimeBy(5_000L)

            composeRule.onNodeWithText("1800*").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithText("555????").performScrollTo().assertIsDisplayed()

            // 3. Cancelling file picker changes nothing
            nextResultCode = Activity.RESULT_CANCELED
            nextUri = null
            composeRule.onNodeWithContentDescription("Import rules from file").performClick()
            composeRule.mainClock.advanceTimeBy(250L)
            assertEquals(2, blockedRepo.getRulesSnapshot().size)

            // 4. Selecting a corrupt non-JSON file shows a clear error snackbar
            nextResultCode = Activity.RESULT_OK
            nextUri = Uri.fromFile(corruptFile)
            composeRule.onNodeWithContentDescription("Import rules from file").performClick()
            composeRule.mainClock.advanceTimeBy(250L)
            composeRule.onNodeWithText("Import failed: Invalid rules file format (expected JSON)").assertIsDisplayed()

            composeRule.mainClock.autoAdvance = true
        } finally {
            composeRule.mainClock.autoAdvance = true
            dbHelper.close()
            dsFile.delete()
            exportFile.delete()
            corruptFile.delete()
        }
    }

    @Test
    fun `MainPhoneScreen displays Google Phone tabs, search bar, and default phone banner`() {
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

        composeRule.onNodeWithText("Search all & actions").assertIsDisplayed()
        composeRule.onNodeWithText("v${BuildConfig.VERSION_NAME}").assertIsDisplayed()
        composeRule.onNodeWithText("Set default").assertIsDisplayed()
        composeRule.onNodeWithText("Favorites").assertIsDisplayed()
        composeRule.onNodeWithText("Recents").assertIsDisplayed()
        composeRule.onAllNodesWithText("Contacts").assertCountEquals(2)
        composeRule.onNodeWithText("Voicemail").assertIsDisplayed()
    }

    @Test
    fun `DialpadSheet enters digits and enables Call button on Pixel 7 viewport`() {
        var calledNumber: String? = null
        composeRule.setContent {
            var input by remember { mutableStateOf("") }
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
                    onCall = { calledNumber = it },
                    onCreateContact = {},
                    onDismiss = {},
                )
            }
        }

        composeRule.onNodeWithText("8").performClick()
        composeRule.onNodeWithText("0").performClick()
        composeRule.onNodeWithText("0").performClick()

        composeRule.onNodeWithText("800").assertIsDisplayed()
        composeRule.onNodeWithText("Call").assertIsEnabled().performClick()
        assertEquals("800", calledNumber)
    }

    private fun ringingCallState() = InCallUiState(
        primaryCall = ManagedCallUi(
            id = "ring1",
            number = "+14155550101",
            displayName = "Mom",
            state = Call.STATE_RINGING,
            connectTimeMillis = 0L,
            isHoldable = false,
            isConference = false,
            verificationStatus = 0,
        )
    )

    @Test
    fun `tapping or short-brushing incoming call bar never answers or declines`() {
        var answered = 0
        var declined = 0
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                InCallScreen(
                    state = ringingCallState(),
                    quickResponses = listOf("I'll call you right back."),
                    onAnswer = { answered++ },
                    onDecline = { declined++ },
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

        // Single taps anywhere on the swipe bar must NOT pick up or decline
        composeRule.onNodeWithTag("incoming_call_swipe_bar").performClick()
        composeRule.onNodeWithText("Answer").performClick()
        composeRule.onNodeWithText("Decline").performClick()

        // Short pocket horizontal brush and vertical rub must NOT pick up or decline
        composeRule.onNodeWithTag("incoming_call_swipe_bar").performTouchInput {
            down(center)
            moveBy(Offset(35f, 0f))
            up()
        }
        composeRule.onNodeWithTag("incoming_call_swipe_bar").performTouchInput {
            swipeUp()
        }

        assertEquals(0, answered)
        assertEquals(0, declined)
    }

    @Test
    fun `swiping left to right answers incoming call and right to left declines`() {
        var answered = 0
        var declined = 0
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                InCallScreen(
                    state = ringingCallState(),
                    quickResponses = listOf("I'll call you right back."),
                    onAnswer = { answered++ },
                    onDecline = { declined++ },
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

        // Full left-to-right swipe across bar answers
        composeRule.onNodeWithTag("incoming_call_swipe_bar").performTouchInput {
            swipeRight()
        }
        assertEquals(1, answered)
        assertEquals(0, declined)

        // Dragging specifically from center puck to right edge also answers
        composeRule.onNodeWithTag("incoming_call_swipe_bar").performTouchInput {
            down(center)
            moveTo(Offset(right - 8f, centerY))
            up()
        }
        assertEquals(2, answered)
        assertEquals(0, declined)

        // Full right-to-left swipe declines
        composeRule.onNodeWithTag("incoming_call_swipe_bar").performTouchInput {
            swipeLeft()
        }
        assertEquals(2, answered)
        assertEquals(1, declined)
    }

    @Test
    fun `declining with quick SMS message still works alongside swipe bar`() {
        var declinedMsg: String? = null
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                InCallScreen(
                    state = ringingCallState(),
                    quickResponses = listOf("I'll call you right back."),
                    onAnswer = {},
                    onDecline = { msg -> declinedMsg = msg },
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

        composeRule.onNodeWithText("Message").performClick()
        composeRule.onNodeWithText("I'll call you right back.").performClick()
        assertEquals("I'll call you right back.", declinedMsg)
    }

    @Test
    fun `InCallScreen pure white color tokens have max luminance and WCAG AA contrast`() {
        val pureWhiteSurfaces = listOf(
            "InCallBackgroundTop" to InCallBackgroundTop,
            "InCallBackgroundMiddle" to InCallBackgroundMiddle,
            "InCallBackgroundBottom" to InCallBackgroundBottom,
            "InCallSwipePuckContainer" to InCallSwipePuckContainer,
        )
        pureWhiteSurfaces.forEach { (name, surface) ->
            assertPureWhiteSurface(surface, name)
            assertTrue(
                "InCallOnBackground vs $name contrast must be >= 4.5:1",
                contrastRatio(InCallOnBackground, surface) >= 4.5f,
            )
            assertTrue(
                "InCallOnBackgroundSecondary vs $name contrast must be >= 4.5:1",
                contrastRatio(InCallOnBackgroundSecondary, surface) >= 4.5f,
            )
            assertTrue(
                "InCallStatusAccent vs $name contrast must be >= 4.5:1",
                contrastRatio(InCallStatusAccent, surface) >= 4.5f,
            )
        }

        val containerSurfaces = listOf(
            "InCallBannerContainer" to InCallBannerContainer,
            "InCallButtonContainer" to InCallButtonContainer,
            "InCallKeypadKeyContainer" to InCallKeypadKeyContainer,
            "InCallSwipeTrackContainer" to InCallSwipeTrackContainer,
            "InCallSwipeAnswerTrackTint" to InCallSwipeAnswerTrackTint,
            "InCallSwipeDeclineTrackTint" to InCallSwipeDeclineTrackTint,
        )
        containerSurfaces.forEach { (name, container) ->
            assertTrue(
                "InCallOnBackground vs $name contrast must be >= 4.5:1",
                contrastRatio(InCallOnBackground, container) >= 4.5f,
            )
        }

        assertTrue(
            "InCallOnBackgroundSecondary vs InCallKeypadKeyContainer contrast must be >= 4.5:1",
            contrastRatio(InCallOnBackgroundSecondary, InCallKeypadKeyContainer) >= 4.5f,
        )
        assertTrue(
            "InCallStatusAccent vs InCallBannerContainer contrast must be >= 4.5:1",
            contrastRatio(InCallStatusAccent, InCallBannerContainer) >= 4.5f,
        )
        assertTrue(
            "InCallStatusAccent vs InCallSwipePuckContainer contrast must be >= 4.5:1",
            contrastRatio(InCallStatusAccent, InCallSwipePuckContainer) >= 4.5f,
        )
        assertTrue(
            "InCallButtonActiveContent vs InCallButtonActiveContainer contrast must be >= 4.5:1",
            contrastRatio(InCallButtonActiveContent, InCallButtonActiveContainer) >= 4.5f,
        )
        assertTrue(
            "White vs CallEndRed contrast must be >= 4.5:1",
            contrastRatio(Color.White, CallEndRed) >= 4.5f,
        )
    }

    @Test
    fun `InCallScreen renders pure white background and legible dark ink for incoming calls even in dark theme`() {
        var answered = 0
        var declinedMsg: String? = null
        var declinedPlain = 0
        var activeCallState by mutableStateOf(Call.STATE_RINGING)
        var hostView: View? = null

        withDebugInspectorInfo {
            composeRule.setContent {
                hostView = LocalView.current
                MyPhoneTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                    InCallScreen(
                        state = inCallState(state = activeCallState, displayName = "Mom", number = "+14155550101"),
                        quickResponses = listOf("I'll call you right back."),
                        onAnswer = { answered++ },
                        onDecline = { msg ->
                            if (msg == null) declinedPlain++ else declinedMsg = msg
                        },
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

            listOf(Call.STATE_RINGING, Call.STATE_SIMULATED_RINGING).forEachIndexed { index, callState ->
                activeCallState = callState
                composeRule.waitForIdle()

                assertInCallRootUsesPureWhiteBackground()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    assertFalse("LocalView.current.isForceDarkAllowed must be false", hostView!!.isForceDarkAllowed)
                }

                val statusColor = composeRule.onNodeWithTag("incall_status_label", useUnmergedTree = true).resolvedTextColor()
                val titleColor = composeRule.onNodeWithTag("incall_caller_title", useUnmergedTree = true).resolvedTextColor()
                val subtitleColor = composeRule.onNodeWithTag("incall_caller_subtitle", useUnmergedTree = true).resolvedTextColor()
                val hintColor = composeRule.onNodeWithTag("incall_swipe_hint", useUnmergedTree = true).resolvedTextColor()
                val msgColor = composeRule.onNodeWithText("Message", useUnmergedTree = true).resolvedTextColor()
                val answerColor = composeRule.onNodeWithText("Answer", useUnmergedTree = true).resolvedTextColor()
                val declineColor = composeRule.onNodeWithText("Decline", useUnmergedTree = true).resolvedTextColor()

                assertEquals(InCallStatusAccent, statusColor)
                assertEquals(InCallOnBackground, titleColor)
                assertEquals(InCallOnBackgroundSecondary, subtitleColor)
                assertEquals(InCallOnBackgroundSecondary, hintColor)
                assertEquals(InCallOnBackground, msgColor)
                assertEquals(InCallOnBackground, answerColor)
                assertEquals(InCallOnBackground, declineColor)

                listOf(statusColor, titleColor, subtitleColor, hintColor, msgColor, answerColor, declineColor).forEach {
                    assertNotEquals(Color.White, it)
                    assertNotEquals(GoogleOnSurfaceDark, it)
                }

                composeRule.onNodeWithTag("incoming_call_swipe_bar").performTouchInput { swipeRight() }
                assertEquals(index + 1, answered)

                composeRule.onNodeWithTag("incoming_call_swipe_bar").performTouchInput { swipeLeft() }
                assertEquals(index + 1, declinedPlain)

                composeRule.onNodeWithTag("incall_quick_reply_button").performClick()
                composeRule.onNodeWithText("Decline with message").assertIsDisplayed()
                composeRule.onNodeWithText("I'll call you right back.").performClick()
                assertEquals("I'll call you right back.", declinedMsg)
            }
        }
    }

    @Test
    fun `InCallScreen renders pure white background and working controls for outgoing calls in light and dark themes`() {
        val scenarios = listOf(
            Call.STATE_DIALING to ThemeMode.LIGHT,
            Call.STATE_DIALING to ThemeMode.DARK,
            Call.STATE_CONNECTING to ThemeMode.LIGHT,
            Call.STATE_CONNECTING to ThemeMode.DARK,
            Call.STATE_SELECT_PHONE_ACCOUNT to ThemeMode.LIGHT,
            Call.STATE_SELECT_PHONE_ACCOUNT to ThemeMode.DARK,
        )

        var activeCallState by mutableStateOf(Call.STATE_DIALING)
        var activeThemeMode by mutableStateOf(ThemeMode.LIGHT)
        var muteCount = 0
        var selectedRoute: AudioRouteOption? = null
        var addCallCount = 0
        var holdCount = 0
        var hangUpCount = 0
        val dtmfDigits = mutableListOf<Char>()
        var hostView: View? = null

        withDebugInspectorInfo {
            composeRule.setContent {
                hostView = LocalView.current
                MyPhoneTheme(themeMode = activeThemeMode, dynamicColor = false) {
                    InCallScreen(
                        state = inCallState(
                            state = activeCallState,
                            displayName = "Alex Mercer",
                            number = "+18005550199",
                            isHoldable = true,
                        ),
                        quickResponses = emptyList(),
                        onAnswer = {},
                        onDecline = {},
                        onHangUp = { hangUpCount++ },
                        onToggleMute = { muteCount++ },
                        onSelectAudioRoute = { selectedRoute = it },
                        onToggleHold = { holdCount++ },
                        onSwapCalls = {},
                        onMergeCalls = {},
                        onAddCall = { addCallCount++ },
                        onPlayDtmf = { dtmfDigits += it },
                    )
                }
            }

            scenarios.forEachIndexed { idx, (callState, themeMode) ->
                activeCallState = callState
                activeThemeMode = themeMode
                selectedRoute = null
                composeRule.waitForIdle()

                assertInCallRootUsesPureWhiteBackground()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    assertFalse("LocalView.current.isForceDarkAllowed must be false", hostView!!.isForceDarkAllowed)
                }

                assertEquals(
                    InCallStatusAccent,
                    composeRule.onNodeWithTag("incall_status_label", useUnmergedTree = true).resolvedTextColor(),
                )
                assertEquals(
                    InCallOnBackground,
                    composeRule.onNodeWithTag("incall_caller_title", useUnmergedTree = true).resolvedTextColor(),
                )
                assertEquals(
                    InCallOnBackgroundSecondary,
                    composeRule.onNodeWithTag("incall_caller_subtitle", useUnmergedTree = true).resolvedTextColor(),
                )
                listOf("Mute", "Keypad", "Phone", "Add call", "Hold").forEach { label ->
                    assertEquals(
                        InCallOnBackground,
                        composeRule.onNodeWithText(label, useUnmergedTree = true).resolvedTextColor(),
                    )
                }

                composeRule.onNodeWithTag("incall_action_mute").performClick()
                composeRule.onNodeWithTag("incall_action_audio").performClick()
                composeRule.onNodeWithTag("incall_action_add_call").performClick()
                composeRule.onNodeWithTag("incall_action_hold").performClick()
                composeRule.onNodeWithTag("incall_end_call_button").performClick()

                assertEquals(idx + 1, muteCount)
                assertEquals(AudioRouteOption.SPEAKER, selectedRoute)
                assertEquals(idx + 1, addCallCount)
                assertEquals(idx + 1, holdCount)
                assertEquals(idx + 1, hangUpCount)

                composeRule.onNodeWithTag("incall_action_keypad").performClick()
                composeRule.onNodeWithTag("incall_ivr_keypad").assertIsDisplayed()
                assertEquals(
                    InCallStatusAccent,
                    composeRule.onNodeWithText("Hide keypad", useUnmergedTree = true).resolvedTextColor(),
                )
                composeRule.onNodeWithTag("incall_ivr_key_5").performClick()
                assertEquals(List(idx + 1) { '5' }, dtmfDigits)

                composeRule.onNodeWithTag("incall_hide_keypad_button").performClick()
                composeRule.onNodeWithTag("incall_action_keypad").assertIsDisplayed()
            }
        }
    }

    @Test
    fun `InCallScreen renders pure white background across active, hold, held-banner, IVR keypad, and ended states`() {
        var swapCount = 0
        var mergeCount = 0
        var holdCount = 0
        var hostView: View? = null

        val heldSecondary = ManagedCallUi(
            id = "sec1",
            number = "+14155550202",
            displayName = "Jordan",
            state = Call.STATE_HOLDING,
            connectTimeMillis = 1000L,
            isHoldable = true,
            isConference = false,
            verificationStatus = 0,
        )

        var currentState by mutableStateOf(
            inCallState(
                state = Call.STATE_ACTIVE,
                displayName = "Bank Support",
                number = "+18005550199",
                isHoldable = true,
                secondaryCall = heldSecondary,
                isMuted = true,
                audioRoute = AudioRouteOption.SPEAKER,
                canMergeConference = false,
                elapsedSeconds = 75L,
            )
        )

        withDebugInspectorInfo {
            composeRule.setContent {
                hostView = LocalView.current
                MyPhoneTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                    InCallScreen(
                        state = currentState,
                        quickResponses = emptyList(),
                        onAnswer = {},
                        onDecline = {},
                        onHangUp = {},
                        onToggleMute = {},
                        onSelectAudioRoute = {},
                        onToggleHold = { holdCount++ },
                        onSwapCalls = { swapCount++ },
                        onMergeCalls = { mergeCount++ },
                        onAddCall = {},
                        onPlayDtmf = {},
                    )
                }
            }

            // 1. Active call with held secondary banner & Swap button
            assertInCallRootUsesPureWhiteBackground()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                assertFalse("LocalView.current.isForceDarkAllowed must be false", hostView!!.isForceDarkAllowed)
            }
            composeRule.onNodeWithTag("incall_held_banner").assertIsDisplayed()
            assertEquals(
                InCallOnBackground,
                composeRule.onNodeWithText("On hold: Jordan", useUnmergedTree = true).resolvedTextColor(),
            )
            val swapNodes = composeRule.onAllNodesWithText("Swap", useUnmergedTree = true)
            swapNodes.assertCountEquals(2)
            assertEquals(InCallStatusAccent, swapNodes[0].resolvedTextColor())
            assertEquals(InCallOnBackground, swapNodes[1].resolvedTextColor())
            assertEquals(
                InCallStatusAccent,
                composeRule.onNodeWithTag("incall_status_label", useUnmergedTree = true).resolvedTextColor(),
            )

            composeRule.onNodeWithTag("incall_held_banner").performClick()
            composeRule.onNodeWithTag("incall_action_swap").performClick()
            assertEquals(2, swapCount)

            // Open IVR keypad on active call
            composeRule.onNodeWithTag("incall_action_keypad").performClick()
            composeRule.onNodeWithTag("incall_ivr_keypad").assertIsDisplayed()
            assertInCallRootUsesPureWhiteBackground()
            assertEquals(
                InCallOnBackground,
                composeRule.onNodeWithText("1", useUnmergedTree = true).resolvedTextColor(),
            )
            assertEquals(
                InCallOnBackgroundSecondary,
                composeRule.onNodeWithText("ABC", useUnmergedTree = true).resolvedTextColor(),
            )
            assertEquals(
                InCallStatusAccent,
                composeRule.onNodeWithText("Hide keypad", useUnmergedTree = true).resolvedTextColor(),
            )
            composeRule.onNodeWithTag("incall_hide_keypad_button").performClick()

            // 2. Conference mergeable active state
            currentState = currentState.copy(canMergeConference = true)
            composeRule.waitForIdle()
            assertInCallRootUsesPureWhiteBackground()
            composeRule.onNodeWithTag("incall_action_merge").performClick()
            assertEquals(1, mergeCount)

            // 3. Holding state
            currentState = inCallState(
                state = Call.STATE_HOLDING,
                displayName = "Bank Support",
                number = "+18005550199",
                isHoldable = true,
            )
            composeRule.waitForIdle()
            assertInCallRootUsesPureWhiteBackground()
            assertEquals(
                InCallStatusAccent,
                composeRule.onNodeWithTag("incall_status_label", useUnmergedTree = true).resolvedTextColor(),
            )
            assertEquals(
                InCallOnBackground,
                composeRule.onNodeWithText("Resume", useUnmergedTree = true).resolvedTextColor(),
            )
            composeRule.onNodeWithTag("incall_action_hold").performClick()
            assertEquals(1, holdCount)

            // 4. Ended state (primaryCall == null)
            currentState = InCallUiState(primaryCall = null)
            composeRule.waitForIdle()
            assertInCallRootUsesPureWhiteBackground()
            composeRule.onNodeWithTag("incall_ended_container").assertIsDisplayed()
            assertEquals(
                InCallOnBackground,
                composeRule.onNodeWithTag("incall_call_ended_text", useUnmergedTree = true).resolvedTextColor(),
            )
        }
    }

    @Test
    fun `InCallScreen dialogs preserve pure white container and light option surfaces even in dark theme`() {
        var currentState by mutableStateOf(
            inCallState(
                state = Call.STATE_RINGING,
                displayName = "Mom",
                number = "+14155550101",
            )
        )

        withDebugInspectorInfo {
            composeRule.setContent {
                MyPhoneTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                    InCallScreen(
                        state = currentState,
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
                        onContinuePostDial = {
                            currentState = currentState.copy(pendingPostDialWait = null)
                        },
                        onCancelSimSelection = {
                            currentState = currentState.copy(pendingSimAccounts = emptyList())
                        },
                    )
                }
            }

            // 1. Quick Replies AlertDialog
            composeRule.onNodeWithTag("incall_quick_reply_button").performClick()
            composeRule.onNodeWithText("Decline with message").assertIsDisplayed()
            assertLightDialogContainerAndInk(
                titleText = "Decline with message",
                bodyOrItemText = "I'll call you right back.",
                expectedItemContainer = GoogleSurfaceContainerLowLight,
                expectedItemTextColor = InCallOnBackground,
                buttonTexts = listOf("Cancel"),
            )
            composeRule.onNodeWithText("Cancel").performClick()

            // 2. Audio Routes AlertDialog (when > 2 routes)
            currentState = inCallState(
                state = Call.STATE_ACTIVE,
                displayName = "Bank Support",
                number = "+18005550199",
                audioRoute = AudioRouteOption.BLUETOOTH,
            ).copy(
                availableRoutes = listOf(
                    AudioRouteOption.EARPIECE,
                    AudioRouteOption.SPEAKER,
                    AudioRouteOption.BLUETOOTH,
                ),
            )
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("incall_action_audio").performClick()
            composeRule.onNodeWithText("Select audio output").assertIsDisplayed()
            assertLightDialogContainerAndInk(
                titleText = "Select audio output",
                bodyOrItemText = "Bluetooth",
                expectedItemContainer = GoogleBluePrimaryContainerLight,
                expectedItemTextColor = GoogleBlueOnPrimaryContainerLight,
                buttonTexts = listOf("Close"),
            )
            assertLightDialogContainerAndInk(
                titleText = "Select audio output",
                bodyOrItemText = "Speaker",
                expectedItemContainer = GoogleSurfaceContainerLowLight,
                expectedItemTextColor = InCallOnBackground,
                buttonTexts = listOf("Close"),
            )
            composeRule.onNodeWithText("Close").performClick()

            // 3. Post-Dial IVR Wait AlertDialog
            currentState = currentState.copy(pendingPostDialWait = "1234#")
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Send IVR tones?").assertIsDisplayed()
            assertLightDialogContainerAndInk(
                titleText = "Send IVR tones?",
                bodyOrItemText = "Send extension \"1234#\" to the call now?",
                expectedItemContainer = null,
                expectedItemTextColor = InCallOnBackground,
                buttonTexts = listOf("Send", "Skip"),
            )
            composeRule.onNodeWithText("Skip").performClick()

            // 4. Dual-SIM Chooser AlertDialog
            currentState = inCallState(
                state = Call.STATE_SELECT_PHONE_ACCOUNT,
                displayName = null,
                number = "+18005550199",
                pendingSimAccounts = listOf(
                    SimAccountOption(index = 0, label = "SIM 1 - Carrier A", description = "+14155550001"),
                    SimAccountOption(index = 1, label = "SIM 2 - Carrier B", description = "+14155550002"),
                ),
            )
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Choose SIM for this call").assertIsDisplayed()
            assertLightDialogContainerAndInk(
                titleText = "Choose SIM for this call",
                bodyOrItemText = "SIM 1 - Carrier A",
                expectedItemContainer = GoogleSurfaceContainerLowLight,
                expectedItemTextColor = InCallOnBackground,
                buttonTexts = listOf("Cancel"),
            )
            assertEquals(
                InCallOnBackgroundSecondary,
                composeRule.onNodeWithText("+14155550001", useUnmergedTree = true).resolvedTextColor(),
            )
            assertEquals(
                InCallOnBackground,
                composeRule.onNodeWithText("Set as default for calls", useUnmergedTree = true).resolvedTextColor(),
            )
        }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h914dp-night-xxhdpi")
    fun `InCallActivity enforces Theme_Phone_InCall, force-dark opt-out, white window, and light bars in night mode and dark settings`() {
        val app = ApplicationProvider.getApplicationContext<MyPhoneApplication>()
        runBlocking {
            withTimeout(5_000L) {
                app.container.settingsRepository.setThemeMode(ThemeMode.DARK)
                app.container.settingsRepository.setDynamicColorEnabled(true)
                app.container.settingsRepository.settingsFlow.first {
                    it.themeMode == ThemeMode.DARK && it.dynamicColorEnabled
                }
            }
        }

        val uiStateField = CallManager::class.java.getDeclaredField("_uiState").apply {
            isAccessible = true
        }
        @Suppress("UNCHECKED_CAST")
        val mutableCallUiState = uiStateField.get(CallManager) as MutableStateFlow<InCallUiState>
        val previousUiState = mutableCallUiState.value

        var controller: ActivityController<InCallActivity>? = null
        try {
            mutableCallUiState.value = inCallState(
                state = Call.STATE_RINGING,
                displayName = "Dinshaw - Work Phone",
                number = "+919154808524",
            )
            controller = Robolectric.buildActivity(InCallActivity::class.java).setup()
            shadowOf(Looper.getMainLooper()).idle()

            val activity = controller.get()
            assertFalse("InCallActivity must remain active while call is active/ringing", activity.isFinishing)

            val activityInfo = activity.packageManager.getActivityInfo(
                ComponentName(activity, InCallActivity::class.java),
                0,
            )
            assertEquals(R.style.Theme_Phone_InCall, activityInfo.theme)

            val forceDarkAttr = activity.theme.obtainStyledAttributes(intArrayOf(android.R.attr.forceDarkAllowed))
            try {
                assertTrue("Theme.Phone.InCall must declare android:forceDarkAllowed", forceDarkAttr.hasValue(0))
                assertFalse(
                    "Resolved Theme.Phone.InCall must set android:forceDarkAllowed = false",
                    forceDarkAttr.getBoolean(0, true),
                )
            } finally {
                forceDarkAttr.recycle()
            }

            val windowBgAttr = activity.theme.obtainStyledAttributes(intArrayOf(android.R.attr.windowBackground))
            try {
                assertTrue("Theme.Phone.InCall must declare android:windowBackground", windowBgAttr.hasValue(0))
                val themeWindowBg = windowBgAttr.getDrawable(0)
                assertTrue(
                    "Theme.Phone.InCall windowBackground must be white ColorDrawable, was $themeWindowBg",
                    themeWindowBg is ColorDrawable && themeWindowBg.color == AndroidColor.WHITE,
                )
            } finally {
                windowBgAttr.recycle()
            }

            val baseTheme = activity.resources.newTheme().apply {
                applyStyle(R.style.Theme_Phone, true)
            }
            val baseForceDarkAttr = baseTheme.obtainStyledAttributes(intArrayOf(android.R.attr.forceDarkAllowed))
            try {
                assertTrue("Base Theme.Phone must declare android:forceDarkAllowed", baseForceDarkAttr.hasValue(0))
                assertFalse(
                    "Base Theme.Phone must set android:forceDarkAllowed = false",
                    baseForceDarkAttr.getBoolean(0, true),
                )
            } finally {
                baseForceDarkAttr.recycle()
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                assertFalse(
                    "window.decorView.isForceDarkAllowed must be false",
                    activity.window.decorView.isForceDarkAllowed,
                )
            }

            val decorBg = activity.window.decorView.background
            assertTrue("InCallActivity decorView background must be a ColorDrawable", decorBg is ColorDrawable)
            assertEquals(AndroidColor.WHITE, (decorBg as ColorDrawable).color)

            val composeHost = findViewByClassNameContains(activity.window.decorView, "AndroidComposeView")
            assertNotNull("InCallActivity must host an AndroidComposeView", composeHost)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                assertFalse(
                    "InCallActivity AndroidComposeView must have isForceDarkAllowed == false",
                    composeHost!!.isForceDarkAllowed,
                )
            }

            val insetsController = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
            assertTrue(
                "Status bar icons must stay dark/light-appearance on pure white call screen in night mode",
                insetsController.isAppearanceLightStatusBars,
            )
            assertTrue(
                "Navigation bar icons must stay dark/light-appearance on pure white call screen in night mode",
                insetsController.isAppearanceLightNavigationBars,
            )
            @Suppress("DEPRECATION")
            assertEquals(AndroidColor.TRANSPARENT, activity.window.statusBarColor)
            @Suppress("DEPRECATION")
            assertEquals(AndroidColor.TRANSPARENT, activity.window.navigationBarColor)
        } finally {
            controller?.pause()?.stop()?.destroy()
            mutableCallUiState.value = previousUiState
            runBlocking {
                withTimeout(5_000L) {
                    app.container.settingsRepository.setThemeMode(ThemeMode.SYSTEM)
                    app.container.settingsRepository.setDynamicColorEnabled(true)
                }
            }
        }
    }

    private fun inCallState(
        state: Int,
        displayName: String? = "Alex Mercer",
        number: String = "+14155550101",
        isHoldable: Boolean = true,
        secondaryCall: ManagedCallUi? = null,
        isMuted: Boolean = false,
        audioRoute: AudioRouteOption = AudioRouteOption.EARPIECE,
        canAddCall: Boolean = true,
        canMergeConference: Boolean = false,
        pendingSimAccounts: List<SimAccountOption> = emptyList(),
        pendingPostDialWait: String? = null,
        elapsedSeconds: Long = 42L,
    ) = InCallUiState(
        primaryCall = ManagedCallUi(
            id = "call-$state",
            number = number,
            displayName = displayName,
            state = state,
            connectTimeMillis = if (state == Call.STATE_ACTIVE) System.currentTimeMillis() - elapsedSeconds * 1000L else 0L,
            isHoldable = isHoldable,
            isConference = false,
            verificationStatus = 0,
        ),
        secondaryCall = secondaryCall,
        pendingSimAccounts = pendingSimAccounts,
        pendingPostDialWait = pendingPostDialWait,
        isMuted = isMuted,
        audioRoute = audioRoute,
        canAddCall = canAddCall,
        canMergeConference = canMergeConference,
        elapsedSeconds = elapsedSeconds,
    )

    private fun contrastRatio(fg: Color, bg: Color): Float {
        val l1 = fg.luminance()
        val l2 = bg.luminance()
        return (max(l1, l2) + 0.05f) / (min(l1, l2) + 0.05f)
    }

    private fun assertPureWhiteSurface(color: Color, label: String) {
        val lum = color.luminance()
        assertTrue("$label must have pure white luminance (>= 0.98), was $lum", lum >= 0.98f)
        assertTrue(
            "$label must have pure white RGB channels (R>=0.99, G>=0.99, B>=0.99), was $color",
            color.red >= 0.99f && color.green >= 0.99f && color.blue >= 0.99f,
        )
        assertEquals("$label must equal Color.White (#FFFFFF)", Color.White, color)
        assertNotEquals("$label must not be black", Color.Black, color)
        assertNotEquals("$label must not be inverted dark navy #101926", Color(0xFF101926), color)
        assertNotEquals("$label must not be legacy dark navy #0E1A2B", Color(0xFF0E1A2B), color)
        assertNotEquals("$label must not be legacy dark navy #15253B", Color(0xFF15253B), color)
        assertNotEquals("$label must not be legacy dark navy #0D141F", Color(0xFF0D141F), color)
        assertNotEquals("$label must not be GoogleSurfaceDark #131314", GoogleSurfaceDark, color)
    }

    private fun SemanticsNodeInteraction.resolvedTextColor(): Color {
        val results = mutableListOf<TextLayoutResult>()
        val action = fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult]
        assertTrue("Expected GetTextLayoutResult action on text node", action.action?.invoke(results) == true)
        assertTrue("Expected non-empty TextLayoutResult list", results.isNotEmpty())
        return results.first().layoutInput.style.color
    }

    private inline fun withDebugInspectorInfo(block: () -> Unit) {
        val prev = isDebugInspectorInfoEnabled
        isDebugInspectorInfoEnabled = true
        try {
            block()
        } finally {
            isDebugInspectorInfoEnabled = prev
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

    private fun assertLightDialogContainerAndInk(
        titleText: String,
        bodyOrItemText: String,
        expectedItemContainer: Color?,
        expectedItemTextColor: Color,
        buttonTexts: List<String>,
    ) {
        val titleNode = composeRule.onNode(
            hasText(titleText) and hasAnyAncestor(isDialog()),
            useUnmergedTree = true,
        )
        assertEquals(InCallOnBackground, titleNode.resolvedTextColor())
        val containerColors = ancestorBackgroundColors(titleNode)
        assertTrue(
            "Dialog '$titleText' must have Color.White container background, found $containerColors",
            Color.White in containerColors,
        )
        assertFalse(
            "Dialog '$titleText' must never use GoogleSurfaceDark, found $containerColors",
            GoogleSurfaceDark in containerColors,
        )

        val itemNode = composeRule.onNode(
            hasText(bodyOrItemText) and hasAnyAncestor(isDialog()),
            useUnmergedTree = true,
        )
        assertEquals(expectedItemTextColor, itemNode.resolvedTextColor())
        if (expectedItemContainer != null) {
            val itemColors = ancestorBackgroundColors(itemNode)
            assertTrue(
                "Dialog item '$bodyOrItemText' must have light container $expectedItemContainer, found $itemColors",
                expectedItemContainer in itemColors && Color.White in itemColors,
            )
            assertFalse(
                "Dialog item '$bodyOrItemText' must never use GoogleSurfaceDark, found $itemColors",
                GoogleSurfaceDark in itemColors,
            )
        }

        buttonTexts.forEach { btn ->
            assertEquals(
                InCallStatusAccent,
                composeRule.onNode(
                    hasText(btn) and hasAnyAncestor(isDialog()),
                    useUnmergedTree = true,
                ).resolvedTextColor(),
            )
        }
    }

    private fun findViewByClassNameContains(root: View, nameFragment: String): View? {
        if (root.javaClass.name.contains(nameFragment)) return root
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                findViewByClassNameContains(root.getChildAt(i), nameFragment)?.let { return it }
            }
        }
        return null
    }

    private fun assertInCallRootUsesPureWhiteBackground() {
        val rootNode = composeRule.onNodeWithTag("incall_screen_root").assertIsDisplayed().fetchSemanticsNode()
        val bgElement = rootNode.layoutInfo.getModifierInfo()
            .mapNotNull { it.modifier as? InspectableValue }
            .firstOrNull { it.nameFallback == "background" }
        assertNotNull("Expected background modifier on incall_screen_root", bgElement)

        val props = bgElement!!.inspectableElements.associate { it.name to it.value }
        val brush = props["brush"] as? Brush
        val color = props["color"] as? Color
        assertTrue("Expected background Brush or Color on incall_screen_root", brush != null || color != null)

        when {
            brush is SolidColor -> assertPureWhiteSurface(brush.value, "incall_screen_root SolidColor")
            brush != null -> throw AssertionError("Expected solid pure white background on incall_screen_root, found brush $brush")
            color != null -> assertPureWhiteSurface(color, "incall_screen_root background Color")
        }
    }
}
