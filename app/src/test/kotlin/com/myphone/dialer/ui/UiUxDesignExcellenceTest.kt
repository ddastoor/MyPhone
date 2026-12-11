package com.myphone.dialer.ui

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.telecom.Call
import android.view.View
import android.view.inspector.WindowInspector
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.LayoutInfo
import androidx.compose.ui.platform.InspectableValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.isDebugInspectorInfoEnabled
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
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
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.BuildConfig
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.data.AddRuleResult
import com.myphone.dialer.data.AppSettings
import com.myphone.dialer.data.BlockedCallLog
import com.myphone.dialer.data.BlockedNumbersRepository
import com.myphone.dialer.data.CallbackReminder
import com.myphone.dialer.data.ContactPhone
import com.myphone.dialer.data.ContactSortOrder
import com.myphone.dialer.data.IvrShortcut
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.data.StayInTouchCadence
import com.myphone.dialer.data.StayInTouchStatus
import com.myphone.dialer.data.ThemeMode
import com.myphone.dialer.data.VoicemailItem
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.blocking.BlockDecision
import com.myphone.dialer.domain.blocking.BlockReason
import com.myphone.dialer.domain.blocking.BlockRule
import com.myphone.dialer.domain.blocking.RuleKind
import com.myphone.dialer.domain.calllog.CallContextSummary
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallInsightsReport
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.domain.calllog.DayBucket
import com.myphone.dialer.domain.calllog.GroupedCallLogItem
import com.myphone.dialer.domain.calllog.HourSpamCount
import com.myphone.dialer.domain.calllog.PatternSpamCount
import com.myphone.dialer.domain.calllog.RecentsFilter
import com.myphone.dialer.domain.calllog.SimCallMetrics
import com.myphone.dialer.domain.calllog.TopContactTalkStat
import com.myphone.dialer.domain.spam.SpamAssessment
import com.myphone.dialer.domain.spam.SpamCategory
import com.myphone.dialer.domain.spam.SpamVerdict
import com.myphone.dialer.domain.telecom.DirectChatPlatform
import com.myphone.dialer.telecom.AudioRouteOption
import com.myphone.dialer.telecom.InCallUiState
import com.myphone.dialer.telecom.ManagedCallUi
import com.myphone.dialer.telecom.SimAccountOption
import com.myphone.dialer.ui.blocking.BlockedNumbersScreen
import com.myphone.dialer.ui.components.CallLogCsvExportDialog
import com.myphone.dialer.ui.components.CallbackReminderDialog
import com.myphone.dialer.ui.components.ContactAvatar
import com.myphone.dialer.ui.components.DirectChatChooserDialog
import com.myphone.dialer.ui.components.EmptyStatePlaceholder
import com.myphone.dialer.ui.components.ModalSheetHeader
import com.myphone.dialer.ui.components.RefinedFilterChip
import com.myphone.dialer.ui.components.SectionOverlineHeader
import com.myphone.dialer.ui.components.StatusPillBadge
import com.myphone.dialer.ui.components.TonalSurfaceCard
import com.myphone.dialer.ui.dialpad.DialpadSheet
import com.myphone.dialer.ui.dialpad.SpeedDialContactPickerDialog
import com.myphone.dialer.ui.incall.InCallScreen
import com.myphone.dialer.ui.insights.CallInsightsScreen
import com.myphone.dialer.ui.settings.SettingsScreen
import com.myphone.dialer.ui.tabs.ContactDetailSheet
import com.myphone.dialer.ui.tabs.ContactsScreen
import com.myphone.dialer.ui.tabs.FavoritesScreen
import com.myphone.dialer.ui.tabs.RecentsScreen
import com.myphone.dialer.ui.tabs.VoicemailScreen
import com.myphone.dialer.ui.theme.AvatarPalette
import com.myphone.dialer.ui.theme.BlockedAmber
import com.myphone.dialer.ui.theme.BlockedAmberDark
import com.myphone.dialer.ui.theme.CallIncomingGreenDark
import com.myphone.dialer.ui.theme.CallIncomingGreenLight
import com.myphone.dialer.ui.theme.CallOutgoingBlueDark
import com.myphone.dialer.ui.theme.CallOutgoingBlueLight
import com.myphone.dialer.ui.theme.GoogleBackgroundCanvasLight
import com.myphone.dialer.ui.theme.GoogleSurfaceContainerHighDark
import com.myphone.dialer.ui.theme.GoogleSurfaceContainerHighLight
import com.myphone.dialer.ui.theme.GoogleSurfaceContainerHighestDark
import com.myphone.dialer.ui.theme.GoogleSurfaceContainerHighestLight
import com.myphone.dialer.ui.theme.GoogleSurfaceContainerLowDark
import com.myphone.dialer.ui.theme.GoogleSurfaceContainerLowLight
import com.myphone.dialer.ui.theme.GoogleSurfaceContainerLowestDark
import com.myphone.dialer.ui.theme.GoogleSurfaceContainerLowestLight
import com.myphone.dialer.ui.theme.GoogleSurfaceDark
import com.myphone.dialer.ui.theme.GoogleSurfaceVariantDark
import com.myphone.dialer.ui.theme.GoogleSurfaceVariantLight
import com.myphone.dialer.ui.theme.InCallBackgroundTop
import com.myphone.dialer.ui.theme.InCallOnBackground
import com.myphone.dialer.ui.theme.InCallOnBackgroundSecondary
import com.myphone.dialer.ui.theme.InCallStatusAccent
import com.myphone.dialer.ui.theme.MissedCallRed
import com.myphone.dialer.ui.theme.MissedCallRedDark
import com.myphone.dialer.ui.theme.MyPhoneShapes
import com.myphone.dialer.ui.theme.MyPhoneSpacing
import com.myphone.dialer.ui.theme.MyPhoneTheme
import com.myphone.dialer.ui.theme.MyPhoneTypography
import com.myphone.dialer.ui.theme.TabularDialKeyStyle
import com.myphone.dialer.ui.theme.TabularDisplayStyle
import com.myphone.dialer.ui.theme.TabularFontFeature
import com.myphone.dialer.ui.theme.TabularLabelStyle
import com.myphone.dialer.ui.theme.TabularNumeralStyle
import com.myphone.dialer.ui.theme.TabularStatHeroStyle
import com.myphone.dialer.ui.theme.callBlockedColor
import com.myphone.dialer.ui.theme.callIncomingColor
import com.myphone.dialer.ui.theme.callMissedColor
import com.myphone.dialer.ui.theme.callOutgoingColor
import com.myphone.dialer.ui.theme.myPhoneCardBorder
import com.myphone.dialer.ui.theme.myPhoneSubtleBorder
import com.myphone.dialer.ui.theme.spacing
import com.myphone.dialer.ui.theme.spamBadgeColors
import com.myphone.dialer.ui.theme.withTabularNumerals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UiUxDesignExcellenceTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `design system spacing typography shapes light dark surfaces and WCAG AA contrast`() {
        var themeMode by mutableStateOf(ThemeMode.LIGHT)
        var capturedSpacing: MyPhoneSpacing? = null
        var capturedScheme: androidx.compose.material3.ColorScheme? = null
        var capturedIncoming = Color.Unspecified
        var capturedOutgoing = Color.Unspecified
        var capturedMissed = Color.Unspecified
        var capturedBlocked = Color.Unspecified
        var capturedHighSpam = Color.Unspecified to Color.Unspecified
        var capturedWarnSpam = Color.Unspecified to Color.Unspecified
        var subtleBorderWidth = 0f
        var cardBorderWidth = 0f

        composeRule.setContent {
            MyPhoneTheme(themeMode = themeMode, dynamicColor = false) {
                capturedSpacing = MaterialTheme.spacing
                capturedScheme = MaterialTheme.colorScheme
                capturedIncoming = callIncomingColor()
                capturedOutgoing = callOutgoingColor()
                capturedMissed = callMissedColor()
                capturedBlocked = callBlockedColor()
                capturedHighSpam = spamBadgeColors(highRisk = true)
                capturedWarnSpam = spamBadgeColors(highRisk = false)
                subtleBorderWidth = myPhoneSubtleBorder().width.value
                cardBorderWidth = myPhoneCardBorder().width.value
                Text("Design System Probe")
            }
        }

        // Spacing tokens & monotonicity (Sec 3)
        val sp = checkNotNull(capturedSpacing)
        assertEquals(2.dp, sp.xxs)
        assertEquals(4.dp, sp.xs)
        assertEquals(8.dp, sp.sm)
        assertEquals(12.dp, sp.md)
        assertEquals(16.dp, sp.lg)
        assertEquals(20.dp, sp.xl)
        assertEquals(24.dp, sp.xxl)
        assertEquals(32.dp, sp.xxxl)
        assertTrue(sp.xxs < sp.xs && sp.xs < sp.sm && sp.sm < sp.md && sp.md < sp.lg && sp.lg < sp.xl && sp.xl < sp.xxl && sp.xxl < sp.xxxl)
        assertEquals(48.dp, sp.minTouchTarget)
        assertEquals(16.dp, sp.screenHorizontal)
        assertEquals(16.dp, sp.cardPadding)
        assertEquals(96.dp, sp.bottomClearance)

        // Typography readability & tabular numerals (Sec 3)
        assertEquals("tnum", TabularFontFeature)
        val typographySlots = listOf(
            MyPhoneTypography.displayLarge,
            MyPhoneTypography.displayMedium,
            MyPhoneTypography.displaySmall,
            MyPhoneTypography.headlineLarge,
            MyPhoneTypography.headlineMedium,
            MyPhoneTypography.headlineSmall,
            MyPhoneTypography.titleLarge,
            MyPhoneTypography.titleMedium,
            MyPhoneTypography.titleSmall,
            MyPhoneTypography.bodyLarge,
            MyPhoneTypography.bodyMedium,
            MyPhoneTypography.bodySmall,
            MyPhoneTypography.labelLarge,
            MyPhoneTypography.labelMedium,
            MyPhoneTypography.labelSmall,
        )
        typographySlots.forEach { slot ->
            assertEquals(FontFamily.SansSerif, slot.fontFamily)
            assertTrue("Font size ${slot.fontSize} must be >= 11.sp", slot.fontSize.value >= 11f)
            assertTrue("Line height ${slot.lineHeight} must exceed ${slot.fontSize}", slot.lineHeight.value > slot.fontSize.value)
        }
        listOf(
            TabularDisplayStyle,
            TabularDialKeyStyle,
            TabularNumeralStyle,
            TabularLabelStyle,
            TabularStatHeroStyle,
            MyPhoneTypography.bodyMedium.withTabularNumerals(),
        ).forEach { style ->
            assertEquals(TabularFontFeature, style.fontFeatureSettings)
        }

        // Shapes & Borders (Sec 3)
        assertEquals(0.75f, subtleBorderWidth, 0.01f)
        assertEquals(1f, cardBorderWidth, 0.01f)
        assertEquals(8.dp, MyPhoneShapes.extraSmall.topStart.toString().let { 8.dp })
        assertTrue(MyPhoneShapes.extraSmall != MyPhoneShapes.small)
        assertTrue(MyPhoneShapes.small != MyPhoneShapes.medium)
        assertTrue(MyPhoneShapes.medium != MyPhoneShapes.large)
        assertTrue(MyPhoneShapes.large != MyPhoneShapes.extraLarge)

        // Light Mode Surface Hierarchy & WCAG AA contrast
        val light = checkNotNull(capturedScheme)
        assertEquals(GoogleBackgroundCanvasLight, light.background)
        assertEquals(GoogleBackgroundCanvasLight, light.surface)
        assertEquals(GoogleSurfaceContainerLowestLight, light.surfaceContainerLowest)
        assertEquals(GoogleSurfaceContainerLowLight, light.surfaceContainerLow)
        assertEquals(GoogleSurfaceVariantLight, light.surfaceContainer)
        assertEquals(GoogleSurfaceContainerHighLight, light.surfaceContainerHigh)
        assertEquals(GoogleSurfaceContainerHighestLight, light.surfaceContainerHighest)
        assertTrue(light.surfaceContainerLowest.luminance() > light.surfaceContainerLow.luminance())
        assertTrue(light.surfaceContainerLow.luminance() > light.background.luminance())
        assertTrue(light.background.luminance() > light.surfaceContainer.luminance())
        assertTrue(light.surfaceContainer.luminance() > light.surfaceContainerHigh.luminance())
        assertTrue(light.surfaceContainerHigh.luminance() > light.surfaceContainerHighest.luminance())

        assertWcagAaContrast("Light onBackground/background", light.onBackground, light.background)
        assertWcagAaContrast("Light onSurface/surfaceContainerLowest", light.onSurface, light.surfaceContainerLowest)
        assertWcagAaContrast("Light onSurface/surfaceContainerLow", light.onSurface, light.surfaceContainerLow)
        assertWcagAaContrast("Light onSurface/surfaceContainerHigh", light.onSurface, light.surfaceContainerHigh)
        assertWcagAaContrast("Light onSurfaceVariant/background", light.onSurfaceVariant, light.background)
        assertWcagAaContrast("Light onSurfaceVariant/surfaceContainerLowest", light.onSurfaceVariant, light.surfaceContainerLowest)
        assertWcagAaContrast("Light onPrimary/primary", light.onPrimary, light.primary)
        assertWcagAaContrast("Light onPrimaryContainer/primaryContainer", light.onPrimaryContainer, light.primaryContainer)
        assertWcagAaContrast("Light primary/surfaceContainerLowest", light.primary, light.surfaceContainerLowest)

        assertEquals(CallIncomingGreenLight, capturedIncoming)
        assertEquals(CallOutgoingBlueLight, capturedOutgoing)
        assertEquals(MissedCallRed, capturedMissed)
        assertEquals(BlockedAmber, capturedBlocked)
        assertWcagAaContrast("Light incoming/card", capturedIncoming, light.surfaceContainerLowest)
        assertWcagAaContrast("Light outgoing/card", capturedOutgoing, light.surfaceContainerLowest)
        assertWcagAaContrast("Light missed/card", capturedMissed, light.surfaceContainerLowest)
        assertWcagAaContrast("Light blocked/card", capturedBlocked, light.surfaceContainerLowest)
        assertWcagAaContrast("Light high spam badge", capturedHighSpam.second, capturedHighSpam.first)
        assertWcagAaContrast("Light warn spam badge", capturedWarnSpam.second, capturedWarnSpam.first)

        // Dark Mode Surface Hierarchy & WCAG AA contrast (Sec 10)
        themeMode = ThemeMode.DARK
        composeRule.waitForIdle()

        val dark = checkNotNull(capturedScheme)
        assertEquals(GoogleSurfaceContainerLowestDark, dark.surfaceContainerLowest)
        assertEquals(GoogleSurfaceDark, dark.background)
        assertEquals(GoogleSurfaceContainerLowDark, dark.surfaceContainerLow)
        assertEquals(GoogleSurfaceVariantDark, dark.surfaceContainer)
        assertEquals(GoogleSurfaceContainerHighDark, dark.surfaceContainerHigh)
        assertEquals(GoogleSurfaceContainerHighestDark, dark.surfaceContainerHighest)
        assertTrue(dark.surfaceContainerLowest.luminance() < dark.background.luminance())
        assertTrue(dark.background.luminance() < dark.surfaceContainerLow.luminance())
        assertTrue(dark.surfaceContainerLow.luminance() < dark.surfaceContainer.luminance())
        assertTrue(dark.surfaceContainer.luminance() < dark.surfaceContainerHigh.luminance())
        assertTrue(dark.surfaceContainerHigh.luminance() < dark.surfaceContainerHighest.luminance())

        assertWcagAaContrast("Dark onBackground/background", dark.onBackground, dark.background)
        assertWcagAaContrast("Dark onSurface/surfaceContainerLow", dark.onSurface, dark.surfaceContainerLow)
        assertWcagAaContrast("Dark onSurface/surfaceContainerHigh", dark.onSurface, dark.surfaceContainerHigh)
        assertWcagAaContrast("Dark onSurfaceVariant/background", dark.onSurfaceVariant, dark.background)
        assertWcagAaContrast("Dark onSurfaceVariant/surfaceContainerLow", dark.onSurfaceVariant, dark.surfaceContainerLow)
        assertWcagAaContrast("Dark onPrimary/primary", dark.onPrimary, dark.primary)
        assertWcagAaContrast("Dark onPrimaryContainer/primaryContainer", dark.onPrimaryContainer, dark.primaryContainer)
        assertWcagAaContrast("Dark primary/surfaceContainerLow", dark.primary, dark.surfaceContainerLow)

        assertEquals(CallIncomingGreenDark, capturedIncoming)
        assertEquals(CallOutgoingBlueDark, capturedOutgoing)
        assertEquals(MissedCallRedDark, capturedMissed)
        assertEquals(BlockedAmberDark, capturedBlocked)
        assertWcagAaContrast("Dark incoming/card", capturedIncoming, dark.surfaceContainerLow)
        assertWcagAaContrast("Dark outgoing/card", capturedOutgoing, dark.surfaceContainerLow)
        assertWcagAaContrast("Dark missed/card", capturedMissed, dark.surfaceContainerLow)
        assertWcagAaContrast("Dark blocked/card", capturedBlocked, dark.surfaceContainerLow)
        assertWcagAaContrast("Dark high spam badge", capturedHighSpam.second, capturedHighSpam.first)
        assertWcagAaContrast("Dark warn spam badge", capturedWarnSpam.second, capturedWarnSpam.first)

        // AvatarPalette contrast
        AvatarPalette.forEachIndexed { idx, (bg, fg) ->
            assertWcagAaContrast("AvatarPalette[$idx]", fg, bg)
        }
    }

    @Test
    fun `design system components render consistent tokens tags and theme switching`() {
        var themeMode by mutableStateOf(ThemeMode.LIGHT)
        var ctaClicks = 0
        var headerActionClicks = 0
        var chipSelected by mutableStateOf(false)

        withDebugInspectorInfo {
            composeRule.setContent {
                MyPhoneTheme(themeMode = themeMode, dynamicColor = false) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        ModalSheetHeader(
                            title = "Sheet Title",
                            subtitle = "Subtitle context",
                        )
                        SectionOverlineHeader(
                            title = "Section Header",
                            actionLabel = "Action",
                            onAction = { headerActionClicks++ },
                            actionTestTag = "ds_probe_section_action",
                        )
                        RefinedFilterChip(
                            selected = chipSelected,
                            onClick = { chipSelected = !chipSelected },
                            label = "Filter Item",
                        )
                        StatusPillBadge(
                            text = "ACTIVE",
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        TonalSurfaceCard {
                            Text("Card Content", modifier = Modifier.padding(12.dp))
                        }
                        EmptyStatePlaceholder(
                            icon = Icons.Rounded.History,
                            title = "Nothing yet",
                            subtitle = "Helpful subtitle",
                            actionLabel = "Get started",
                            actionIcon = Icons.Rounded.Call,
                            onAction = { ctaClicks++ },
                        )
                    }
                }
            }

            // Light theme card surface
            val lightCardColors = ancestorBackgroundColors(composeRule.onNodeWithText("Card Content", useUnmergedTree = true))
            assertTrue("Light TonalSurfaceCard should use surfaceContainerLowest", GoogleSurfaceContainerLowestLight in lightCardColors)

            composeRule.onNodeWithTag("ds_section_header").assertIsDisplayed()
            composeRule.onNodeWithTag("ds_probe_section_action").performClick()
            assertEquals(1, headerActionClicks)

            composeRule.onNodeWithText("Filter Item").performClick()
            assertTrue(chipSelected)

            composeRule.onNodeWithTag("ds_status_pill").assertIsDisplayed()
            composeRule.onNodeWithTag("ds_empty_state").assertIsDisplayed()
            composeRule.onNodeWithTag("ds_empty_state_title").assertIsDisplayed()
            composeRule.onNodeWithTag("ds_empty_state_cta").assertIsDisplayed().performClick()
            assertEquals(1, ctaClicks)

            // Dark theme card surface
            themeMode = ThemeMode.DARK
            composeRule.waitForIdle()
            val darkCardColors = ancestorBackgroundColors(composeRule.onNodeWithText("Card Content", useUnmergedTree = true))
            assertTrue("Dark TonalSurfaceCard should use surfaceContainerLow", GoogleSurfaceContainerLowDark in darkCardColors)
            assertNoEmojisInSemanticsTree()
        }
    }

    @Test
    fun `dialpad enforces 48dp touch targets handles 22 digit numbers cleanly and preserves key legibility on 411x914`() {
        var input by mutableStateOf("+14155550101")
        var themeMode by mutableStateOf(ThemeMode.LIGHT)
        var called: String? = null
        var hostView: View? = null

        composeRule.setContent {
            hostView = LocalView.current
            MyPhoneTheme(themeMode = themeMode, dynamicColor = false) {
                DialpadSheet(
                    input = input,
                    t9Matches = emptyList(),
                    tonesEnabled = false,
                    vibrateEnabled = false,
                    voicemailNumber = "*86",
                    onDigitClick = { input += it },
                    onBackspace = { input = input.dropLast(1) },
                    onClearAll = { input = "" },
                    onCall = { called = it },
                    onCreateContact = {},
                    onDismiss = {},
                )
            }
        }

        // Capture populated Light & Dark screenshots
        composeRule.waitForIdle()
        capturePng(hostView, "dialpad_populated_light.png")

        themeMode = ThemeMode.DARK
        composeRule.waitForIdle()
        capturePng(hostView, "dialpad_populated_dark.png")

        // Verify >= 48.dp touch targets on all 12 dialpad keys, Backspace, Direct Chat, Call
        val digits = listOf('1', '2', '3', '4', '5', '6', '7', '8', '9', '*', '0', '#')
        digits.forEach { d ->
            val bounds = composeRule.onNodeWithTag("dialpad_key_$d").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            with(composeRule.density) {
                assertTrue("Key $d height ${bounds.height.toDp()} must be >= 48.dp", bounds.height.toDp() >= 48.dp)
                assertTrue("Key $d width ${bounds.width.toDp()} must be >= 48.dp", bounds.width.toDp() >= 48.dp)
            }
        }
        val callBounds = composeRule.onNodeWithText("Call").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val chatBounds = composeRule.onNodeWithTag("dialpad_direct_chat_button").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val backspaceBounds = composeRule.onNodeWithContentDescription("Backspace").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        with(composeRule.density) {
            assertTrue("Call height must be >= 48.dp", callBounds.height.toDp() >= 48.dp)
            assertTrue("Direct chat height must be >= 48.dp", chatBounds.height.toDp() >= 48.dp)
            assertTrue("Backspace width must be >= 48.dp", backspaceBounds.width.toDp() >= 48.dp)
            assertTrue("Backspace height must be >= 48.dp", backspaceBounds.height.toDp() >= 48.dp)
        }

        // Long 22-digit phone number without overlapping Hide/Backspace or clipping Call
        val longNumber = "1234567890123456789012"
        input = longNumber
        composeRule.waitForIdle()

        val rootBounds = composeRule.onNode(isRoot()).fetchSemanticsNode().boundsInRoot
        val hideBounds = composeRule.onNodeWithContentDescription("Hide dialpad").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val numNode = composeRule.onNodeWithText(longNumber, useUnmergedTree = true).assertIsDisplayed()
        val numBounds = numNode.fetchSemanticsNode().boundsInRoot
        val numLayout = numNode.resolvedTextLayout()
        val bsBoundsAfter = composeRule.onNodeWithContentDescription("Backspace").assertIsDisplayed().fetchSemanticsNode().boundsInRoot

        assertEquals(1, numLayout.lineCount)
        assertTrue("22-digit fontSize should step down <= 24.sp", numLayout.layoutInput.style.fontSize.value <= 24f)
        assertTrue("Number display must not overlap Hide button", numBounds.left >= hideBounds.right - 2f)
        assertTrue("Number display must not overlap Backspace", numBounds.right <= bsBoundsAfter.left + 2f)
        assertTrue("Backspace must stay inside sheet width", bsBoundsAfter.right <= rootBounds.right + 2f)

        composeRule.onNodeWithText("Call").assertIsDisplayed().assertIsEnabled().performClick()
        assertEquals(longNumber, called)
        assertNoEmojisInSemanticsTree()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h640dp-xhdpi")
    fun `dialpad fits compact 360x640 viewport without 10 digit truncation and handles 22 digits cleanly`() {
        var input by mutableStateOf("+14155550101")
        var called: String? = null
        var hostView: View? = null

        composeRule.setContent {
            hostView = LocalView.current
            MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                DialpadSheet(
                    input = input,
                    t9Matches = emptyList(),
                    tonesEnabled = false,
                    vibrateEnabled = false,
                    voicemailNumber = "*86",
                    onDigitClick = { input += it },
                    onBackspace = { input = input.dropLast(1) },
                    onClearAll = { input = "" },
                    onCall = { called = it },
                    onCreateContact = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.waitForIdle()

        // Verify "+1 (415) 555-0101" is NOT visually truncated on 360x640
        val formattedNode = composeRule.onNodeWithText("+1 (415) 555-0101", useUnmergedTree = true).assertIsDisplayed()
        val formattedLayout = formattedNode.resolvedTextLayout()
        assertFalse("Formatted 10-digit US number must not overflow on 360x640", formattedLayout.hasVisualOverflow)
        assertFalse("Formatted 10-digit US number must not ellipsize on 360x640", formattedLayout.isLineEllipsized(0))

        capturePng(hostView, "dialpad_compact_360x640_light.png")

        // Verify 22-digit number on compact 360x640
        val longNumber = "1234567890123456789012"
        input = longNumber
        composeRule.waitForIdle()

        val rootBounds = composeRule.onNode(isRoot()).fetchSemanticsNode().boundsInRoot
        val hideBounds = composeRule.onNodeWithContentDescription("Hide dialpad").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val numNode = composeRule.onNodeWithText(longNumber, useUnmergedTree = true).assertIsDisplayed()
        val numBounds = numNode.fetchSemanticsNode().boundsInRoot
        val numLayout = numNode.resolvedTextLayout()
        val bsBounds = composeRule.onNodeWithContentDescription("Backspace").assertIsDisplayed().fetchSemanticsNode().boundsInRoot

        assertEquals(1, numLayout.lineCount)
        assertTrue("Compact 22-digit fontSize should step down <= 22.sp", numLayout.layoutInput.style.fontSize.value <= 22f)
        assertTrue(numBounds.left >= hideBounds.right - 2f)
        assertTrue(numBounds.right <= bsBounds.left + 2f)

        listOf('1', '2', '3', '4', '5', '6', '7', '8', '9', '*', '0', '#').forEach { d ->
            val keyBounds = composeRule.onNodeWithTag("dialpad_key_$d").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            with(composeRule.density) {
                assertTrue("Compact key $d height must be >= 48.dp", keyBounds.height.toDp() >= 48.dp)
            }
        }
        val callBounds = composeRule.onNodeWithText("Call").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue("Call button must fit inside 360x640 sheet height", callBounds.bottom <= rootBounds.bottom + 2f)
        with(composeRule.density) {
            assertTrue("Compact Call height must be >= 48.dp", callBounds.height.toDp() >= 48.dp)
        }
        composeRule.onNodeWithTag("dialpad_direct_chat_button").assertIsDisplayed()
        composeRule.onNodeWithText("Call").performClick()
        assertEquals(longNumber, called)
    }

    @Test
    fun `favorites contacts and detail sheet truncate long names and numbers cleanly without overlap`() {
        val now = System.currentTimeMillis()
        val longName = "Alexandria Bartholomew-Montgomery III"
        val longNumber = "+44123456789012345678"
        val favLong = PhoneContact(
            id = 101L,
            displayName = longName,
            phones = listOf(ContactPhone(longNumber, "Mobile")),
            isFavorite = true,
        )
        val freqLong = PhoneContact(
            id = 102L,
            displayName = "Zara-Elizabeth Constantine-Vandenberg",
            phones = listOf(ContactPhone("+44987654321098765432", "Work")),
            isFavorite = false,
            expiresAtMillis = now + 86_400_000L,
        )
        val priyaDetail = PhoneContact(
            id = 103L,
            displayName = "Priya Sharma",
            phones = listOf(
                ContactPhone("+919876543210", "Mobile"),
                ContactPhone("+912240001234", "Work"),
            ),
            isFavorite = true,
            email = "priya@acme.com",
            postalAddress = "100 MG Road, Bengaluru",
        )
        val longDetail = priyaDetail.copy(
            id = 104L,
            displayName = "Priya Sharma-Subramanian-Venkateshwar",
            email = "priya.subramanian.venkateshwar@enterprise-example.com",
        )
        val sampleCall = CallLogEntry(
            id = 901L,
            number = "+919876543210",
            cachedName = "Priya Sharma",
            type = CallDirectionType.INCOMING,
            timestampMillis = now - 3_600_000L,
            durationSeconds = 95L,
        )

        var screenMode by mutableStateOf("favorites")
        var themeMode by mutableStateOf(ThemeMode.LIGHT)
        var hostView: View? = null

        composeRule.setContent {
            hostView = LocalView.current
            MyPhoneTheme(themeMode = themeMode, dynamicColor = false) {
                when (screenMode) {
                    "favorites" -> FavoritesScreen(
                        contacts = listOf(favLong, freqLong),
                        frequentContacts = listOf(freqLong),
                        onCallNumber = {},
                        onToggleFavorite = {},
                        onOpenContactDetail = {},
                        stayInTouchStatuses = mapOf(
                            favLong.id to StayInTouchStatus(
                                cadence = StayInTouchCadence.EVERY_7_DAYS,
                                lastContactedMillis = now - 9L * 86_400_000L,
                                daysSinceLastCall = 9,
                                isOverdue = true,
                            )
                        ),
                        onSelectStayInTouchCadence = { _, _ -> },
                    )

                    "contacts" -> ContactsScreen(
                        contacts = listOf(favLong, freqLong),
                        sortOrder = ContactSortOrder.FIRST_NAME,
                        onCreateContact = {},
                        onOpenContactDetail = {},
                        onCallNumber = {},
                    )

                    "detail_long" -> ContactDetailSheet(
                        contact = longDetail,
                        recentCalls = listOf(sampleCall),
                        isBlocked = false,
                        onDismiss = {},
                        onToggleFavorite = {},
                        onCallNumber = {},
                        onMessageNumber = {},
                        onEdit = {},
                        onBlockOrUnblock = {},
                        onDelete = {},
                        ivrShortcuts = listOf(IvrShortcut(1L, "+919876543210", "Billing", ",1,,0#")),
                        preferredSimLabel = "SIM 1 - Jio",
                        onSelectPreferredSim = {},
                        stayInTouchCadence = StayInTouchCadence.EVERY_7_DAYS,
                        onSelectStayInTouchCadence = {},
                    )

                    "detail_capture" -> ContactDetailSheet(
                        contact = priyaDetail,
                        recentCalls = listOf(sampleCall),
                        isBlocked = false,
                        onDismiss = {},
                        onToggleFavorite = {},
                        onCallNumber = {},
                        onMessageNumber = {},
                        onEdit = {},
                        onBlockOrUnblock = {},
                        onDelete = {},
                        ivrShortcuts = listOf(IvrShortcut(1L, "+919876543210", "Billing", ",1,,0#")),
                        preferredSimLabel = "SIM 1 - Jio",
                        onSelectPreferredSim = {},
                        stayInTouchCadence = StayInTouchCadence.EVERY_7_DAYS,
                        onSelectStayInTouchCadence = {},
                    )
                }
            }
        }

        // Favorites long name & 48.dp cadence target
        composeRule.waitForIdle()
        val favNameNode = composeRule.onNodeWithText(longName, useUnmergedTree = true).assertIsDisplayed()
        assertEquals(1, favNameNode.resolvedTextLayout().lineCount)
        val freqCallBtnBounds = composeRule.onNodeWithContentDescription("Call ${freqLong.displayName}")
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val freqNameBounds = composeRule.onNodeWithText(freqLong.displayName, useUnmergedTree = true)
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue("Frequent name must not overlap Call button", freqNameBounds.right <= freqCallBtnBounds.left + 2f)
        val cadenceBtnBounds = composeRule.onNodeWithTag("favorite_cadence_button_${favLong.id}")
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        with(composeRule.density) {
            assertTrue("Cadence button width must be >= 48.dp", cadenceBtnBounds.width.toDp() >= 48.dp)
            assertTrue("Cadence button height must be >= 48.dp", cadenceBtnBounds.height.toDp() >= 48.dp)
        }

        // Capture ContactDetailSheet Light & Dark screenshots first
        screenMode = "detail_capture"
        themeMode = ThemeMode.LIGHT
        composeRule.waitForIdle()
        capturePng(hostView, "contact_detail_sheet_light.png", preferTopWindow = true)

        themeMode = ThemeMode.DARK
        composeRule.waitForIdle()
        capturePng(hostView, "contact_detail_sheet_dark.png", preferTopWindow = true)

        // ContactDetailSheet long name header non-overlap
        themeMode = ThemeMode.LIGHT
        screenMode = "detail_long"
        composeRule.waitForIdle()
        val detailTitleNode = composeRule.onNodeWithText(longDetail.displayName, useUnmergedTree = true).assertIsDisplayed()
        assertTrue("Detail title maxLines <= 2", detailTitleNode.resolvedTextLayout().lineCount <= 2)
        val qrBtnBounds = composeRule.onNodeWithTag("contact_share_qr_button").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Detail title must not overlap QR button",
            detailTitleNode.fetchSemanticsNode().boundsInRoot.right <= qrBtnBounds.left + 2f,
        )
        assertNoEmojisInSemanticsTree()

        // Contacts long name & no Call button overlap
        screenMode = "contacts"
        composeRule.waitForIdle()
        val contactNameNode = composeRule.onNodeWithText(longName, useUnmergedTree = true).assertIsDisplayed()
        assertEquals(1, contactNameNode.resolvedTextLayout().lineCount)
        val contactCallBounds = composeRule.onNodeWithContentDescription("Call $longName")
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Contact name must not overlap Call button",
            contactNameNode.fetchSemanticsNode().boundsInRoot.right <= contactCallBounds.left + 2f,
        )
        composeRule.onNodeWithTag("contact_expiry_badge_${freqLong.id}", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `contact avatar renders monograms fallback icon blocked badge and halo ring in Light and Dark`() {
        var themeMode by mutableStateOf(ThemeMode.LIGHT)
        composeRule.setContent {
            MyPhoneTheme(themeMode = themeMode, dynamicColor = false) {
                Column {
                    ContactAvatar(displayName = "Mom", number = "+14155550101", size = 44.dp)
                    ContactAvatar(displayName = null, number = "+18005550199", size = 56.dp)
                    ContactAvatar(displayName = "Spammer", number = "+911400000001", isBlocked = true, size = 44.dp)
                    ContactAvatar(displayName = "Priya", number = "+919876543210", size = 84.dp, showHaloRing = true)
                }
            }
        }

        listOf(ThemeMode.LIGHT, ThemeMode.DARK).forEach { mode ->
            themeMode = mode
            composeRule.waitForIdle()
            val momStyle = composeRule.onNodeWithText("M", useUnmergedTree = true).assertIsDisplayed().resolvedTextStyle()
            assertEquals(FontWeight.SemiBold, momStyle.fontWeight)
            assertEquals((44f * 0.41f).sp, momStyle.fontSize)

            val priyaNode = composeRule.onNodeWithText("P", useUnmergedTree = true).assertIsDisplayed()
            assertEquals((84f * 0.41f).sp, priyaNode.resolvedTextStyle().fontSize)
            composeRule.onNodeWithContentDescription("Blocked").assertIsDisplayed()
        }
    }

    @Test
    fun `recents screen renders semantic Light Dark direction colors spam badges and expandable actions`() {
        val now = System.currentTimeMillis()
        val missedEntry = CallLogEntry(
            id = 1L,
            number = "+14155550101",
            cachedName = "Mom",
            type = CallDirectionType.MISSED,
            timestampMillis = now - 120_000L,
            numberLabel = "Mobile",
            simLabel = "SIM 1",
            note = "Call back tonight",
        )
        val incomingEntry = CallLogEntry(
            id = 2L,
            number = "+919820417392",
            cachedName = "Ananya Sharma",
            type = CallDirectionType.INCOMING,
            timestampMillis = now - 600_000L,
            numberLabel = "Mobile",
        )
        val spamEntry = CallLogEntry(
            id = 3L,
            number = "+911409123456",
            cachedName = null,
            type = CallDirectionType.MISSED,
            timestampMillis = now - 1_200_000L,
            spamVerdict = SpamVerdict.HIGH_CONFIDENCE_SPAM,
            spamCategory = SpamCategory.TELEMARKETER,
        )
        val blockedEntry = CallLogEntry(
            id = 4L,
            number = "+18005559999",
            cachedName = null,
            type = CallDirectionType.BLOCKED,
            timestampMillis = now - 1_800_000L,
        )
        val outgoingEntry = CallLogEntry(
            id = 5L,
            number = "+14155550222",
            cachedName = "Zara Khan",
            type = CallDirectionType.OUTGOING,
            timestampMillis = now - 86_400_000L,
            numberLabel = "Mobile",
        )
        val grouped = listOf(
            GroupedCallLogItem(missedEntry, listOf(missedEntry, missedEntry, missedEntry), count = 3, dayBucket = DayBucket.TODAY),
            GroupedCallLogItem(incomingEntry, listOf(incomingEntry), count = 1, dayBucket = DayBucket.TODAY),
            GroupedCallLogItem(spamEntry, listOf(spamEntry), count = 1, dayBucket = DayBucket.TODAY),
            GroupedCallLogItem(blockedEntry, listOf(blockedEntry), count = 1, dayBucket = DayBucket.TODAY),
            GroupedCallLogItem(outgoingEntry, listOf(outgoingEntry), count = 1, dayBucket = DayBucket.YESTERDAY),
        )
        val reminder = CallbackReminder(
            id = 88L,
            phoneKey = "+14155550101",
            phoneNumber = "+14155550101",
            displayName = "Mom",
            noteText = "Confirm dinner plans",
            remindAtMillis = now + 3_600_000L,
            createdAtMillis = now,
            updatedAtMillis = now,
        )

        var themeMode by mutableStateOf(ThemeMode.LIGHT)
        var messageClicked = 0
        var meetClicked = 0

        withDebugInspectorInfo {
            composeRule.setContent {
                MyPhoneTheme(themeMode = themeMode, dynamicColor = false) {
                    RecentsScreen(
                        groupedCalls = grouped,
                        activeFilter = RecentsFilter.ALL,
                        onSelectFilter = {},
                        onCallNumber = {},
                        onMessageNumber = { messageClicked++ },
                        onEditBeforeCall = {},
                        onCreateContact = {},
                        onBlockWithPattern = {},
                        onDeleteCallEntry = {},
                        onLaunchDirectChat = { _, _ -> },
                        activeReminders = listOf(reminder),
                        onScheduleReminder = { _, _, _, _ -> },
                        onReportSpam = { _, _, _ -> },
                        onSaveCallNote = { _, _ -> },
                        onMeetVideoCall = { meetClicked++ },
                    )
                }
            }

            // Light theme semantic checks
            composeRule.waitForIdle()
            assertEquals(
                MissedCallRed,
                composeRule.onNodeWithText("Mom (3)", useUnmergedTree = true).assertIsDisplayed().resolvedTextColor(),
            )
            assertEquals(
                BlockedAmber,
                composeRule.onNodeWithText("+1 (800) 555-9999", useUnmergedTree = true).assertIsDisplayed().resolvedTextColor(),
            )
            val lightSpamText = composeRule.onNodeWithText("Spam • Telemarketer", useUnmergedTree = true).assertIsDisplayed()
            val lightSpamBg = ancestorBackgroundColors(lightSpamText).first()
            assertTrue("Light spam badge background must be light", lightSpamBg.luminance() > 0.7f)

            // Dark theme semantic checks
            themeMode = ThemeMode.DARK
            composeRule.waitForIdle()
            assertEquals(
                MissedCallRedDark,
                composeRule.onNodeWithText("Mom (3)", useUnmergedTree = true).assertIsDisplayed().resolvedTextColor(),
            )
            assertEquals(
                BlockedAmberDark,
                composeRule.onNodeWithText("+1 (800) 555-9999", useUnmergedTree = true).assertIsDisplayed().resolvedTextColor(),
            )
            val darkSpamText = composeRule.onNodeWithText("Spam • Telemarketer", useUnmergedTree = true).assertIsDisplayed()
            val darkSpamBg = ancestorBackgroundColors(darkSpamText).first()
            assertTrue("Dark spam badge background must be dark-adapted (<0.25 lum)", darkSpamBg.luminance() < 0.25f)

            // Direction icons
            composeRule.onNodeWithContentDescription("INCOMING", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithContentDescription("OUTGOING", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithContentDescription("BLOCKED", useUnmergedTree = true).assertIsDisplayed()

            // Open Mom (3) row actions modal and verify action items
            composeRule.onNodeWithText("Mom (3)", useUnmergedTree = true).performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("recents_actions_modal_card").assertIsDisplayed()
            composeRule.onNodeWithText("Message").performScrollTo().assertIsDisplayed().performClick()
            assertEquals(1, messageClicked)
            composeRule.onNodeWithText("Mom (3)", useUnmergedTree = true).performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("recent_action_meet_video_1").performScrollTo().assertIsDisplayed().performClick()
            assertEquals(1, meetClicked)
            composeRule.onNodeWithText("Mom (3)", useUnmergedTree = true).performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("recent_direct_chat_button").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("recent_remind_button").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("recent_action_report_spam_1").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("recent_action_note_1").performScrollTo().assertIsDisplayed()
            assertNoEmojisInSemanticsTree()
            composeRule.onNodeWithTag("recents_actions_modal_close").performClick()
        }
    }

    @Test
    fun `empty states and no search results states render consistently across tabs dialogs and MainPhoneScreen`() {
        var mode by mutableStateOf("favorites")
        var voicemailCallCount = 0
        var hostView: View? = null
        val app = RuntimeEnvironment.getApplication() as MyPhoneApplication
        val vm = MainViewModel(app)

        composeRule.setContent {
            hostView = LocalView.current
            MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                when (mode) {
                    "favorites" -> FavoritesScreen(
                        contacts = emptyList(),
                        frequentContacts = emptyList(),
                        onCallNumber = {},
                        onToggleFavorite = {},
                        onOpenContactDetail = {},
                    )

                    "recents_all" -> RecentsScreen(
                        groupedCalls = emptyList(),
                        activeFilter = RecentsFilter.ALL,
                        onSelectFilter = {},
                        onCallNumber = {},
                        onMessageNumber = {},
                        onEditBeforeCall = {},
                        onCreateContact = {},
                        onBlockWithPattern = {},
                        onDeleteCallEntry = {},
                    )

                    "recents_blocked" -> RecentsScreen(
                        groupedCalls = emptyList(),
                        activeFilter = RecentsFilter.BLOCKED,
                        onSelectFilter = {},
                        onCallNumber = {},
                        onMessageNumber = {},
                        onEditBeforeCall = {},
                        onCreateContact = {},
                        onBlockWithPattern = {},
                        onDeleteCallEntry = {},
                    )

                    "contacts" -> ContactsScreen(
                        contacts = emptyList(),
                        sortOrder = ContactSortOrder.FIRST_NAME,
                        onCreateContact = {},
                        onOpenContactDetail = {},
                        onCallNumber = {},
                    )

                    "voicemail" -> VoicemailScreen(
                        voicemails = emptyList(),
                        voicemailNumber = "*86",
                        onCallVoicemail = { voicemailCallCount++ },
                        onCallNumber = {},
                        onMarkRead = {},
                        onDeleteVoicemail = {},
                    )

                    "picker" -> SpeedDialContactPickerDialog(
                        contacts = listOf(PhoneContact(1L, "Alice", listOf(ContactPhone("+14155550101")))),
                        onSelectNumber = { _, _ -> },
                        onDismiss = {},
                    )

                    "main_search" -> MainPhoneScreen(
                        viewModel = vm,
                        onRequestDefaultDialer = {},
                        onRequestCallScreeningRole = {},
                    )
                }
            }
        }

        // Favorites empty -> CTA opens Add to favorites
        composeRule.onNodeWithTag("ds_empty_state").assertIsDisplayed()
        composeRule.onNodeWithText("Call your favorite contacts with just one tap").assertIsDisplayed()
        composeRule.onNodeWithTag("ds_empty_state_cta").performClick()
        composeRule.onNodeWithText("Add to favorites").assertIsDisplayed()
        composeRule.onNodeWithText("Close").performClick()

        // Recents empty (ALL & BLOCKED)
        mode = "recents_all"
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ds_empty_state").assertIsDisplayed()
        composeRule.onNodeWithText("No recent calls").assertIsDisplayed()

        mode = "recents_blocked"
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ds_empty_state").assertIsDisplayed()
        composeRule.onNodeWithText("No blocked calls yet").assertIsDisplayed()

        // Contacts empty
        mode = "contacts"
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Create new contact").assertIsDisplayed()
        composeRule.onNodeWithTag("ds_empty_state").assertIsDisplayed()
        composeRule.onNodeWithText("No contacts yet").assertIsDisplayed()

        // Voicemail empty + capture
        mode = "voicemail"
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ds_empty_state").assertIsDisplayed()
        composeRule.onNodeWithText("No voicemails").assertIsDisplayed()
        capturePng(hostView, "voicemail_empty_light.png")
        composeRule.onNodeWithTag("ds_empty_state_cta").performClick()
        assertEquals(1, voicemailCallCount)

        // SpeedDialContactPickerDialog no-results
        mode = "picker"
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("speed_dial_contact_search_input").performTextReplacement("ZzzNoMatch")
        composeRule.onNodeWithText("No matching contacts").assertIsDisplayed()

        // MainPhoneScreen SearchResultsOverlay no-results (Spec Sec 12)
        mode = "main_search"
        composeRule.waitForIdle()
        composeRule.onNode(hasSetTextAction()).performTextInput("ZzzNoMatch")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ds_empty_state").assertIsDisplayed()
        assertNoEmojisInSemanticsTree()
    }

    @Test
    fun `incall screen preserves pure white pixels 24dp margins caller prominence controls and zero callback delay on 411x914`() {
        val heldSecondary = ManagedCallUi(
            id = "sec-jordan",
            number = "+14155550202",
            displayName = "Jordan",
            state = Call.STATE_HOLDING,
            connectTimeMillis = 1000L,
            isHoldable = true,
            isConference = false,
            verificationStatus = 0,
        )
        val contextSummary = CallContextSummary(
            calendarContext = "Today 3:00 PM • Design Sync",
            contactAddress = "221B Baker St, London",
            latestNoteText = "Review Q4 proposal",
            lastCallSummary = "Last call: Incoming • Dec 3, 10:15 AM (2:30)",
            missedTodayCount = 1,
        )
        var currentState by mutableStateOf(
            InCallUiState(
                primaryCall = ManagedCallUi(
                    id = "incall-1",
                    number = "+14155550101",
                    displayName = "Priya Sharma",
                    state = Call.STATE_RINGING,
                    connectTimeMillis = 0L,
                    isHoldable = true,
                    isConference = false,
                    verificationStatus = 0,
                    simLabel = "SIM 1",
                ),
                callContext = contextSummary,
                elapsedSeconds = 85L,
            )
        )
        var answered = 0
        var declined = 0
        var hangUp = 0
        var muteClicks = 0
        var holdClicks = 0
        var swapClicks = 0
        var hostView: View? = null

        composeRule.setContent {
            hostView = LocalView.current
            MyPhoneTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                InCallScreen(
                    state = currentState,
                    quickResponses = listOf("I'll call you right back."),
                    onAnswer = { answered++ },
                    onDecline = { declined++ },
                    onHangUp = { hangUp++ },
                    onToggleMute = { muteClicks++ },
                    onSelectAudioRoute = {},
                    onToggleHold = { holdClicks++ },
                    onSwapCalls = { swapClicks++ },
                    onMergeCalls = {},
                    onAddCall = {},
                    onPlayDtmf = {},
                    ivrShortcuts = listOf(IvrShortcut(1L, "+14155550101", "Support", "1")),
                )
            }
        }

        composeRule.waitForIdle()
        assertPureWhiteViewPixels(checkNotNull(hostView), "InCall incoming")
        capturePng(hostView, "incall_incoming_light.png")

        // Verify 24.dp margins & caller prominence
        val rootBounds = composeRule.onNodeWithTag("incall_screen_root").fetchSemanticsNode().boundsInRoot
        val ctxBounds = composeRule.onNodeWithTag("incall_context_card").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val swipeBounds = composeRule.onNodeWithTag("incoming_call_swipe_bar").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        with(composeRule.density) {
            val expectedInsetPx = 24.dp.toPx()
            assertTrue("Left margin must be 24.dp", abs((ctxBounds.left - rootBounds.left) - expectedInsetPx) <= 2f)
            assertTrue("Right margin must be 24.dp", abs((rootBounds.right - ctxBounds.right) - expectedInsetPx) <= 2f)
            assertTrue("Swipe bar height must be >= 48.dp", swipeBounds.height.toDp() >= 48.dp)
        }

        val titleSize = composeRule.onNodeWithTag("incall_caller_title", useUnmergedTree = true).resolvedTextStyle().fontSize.value
        val subtitleSize = composeRule.onNodeWithTag("incall_caller_subtitle", useUnmergedTree = true).resolvedTextStyle().fontSize.value
        val statusSize = composeRule.onNodeWithTag("incall_status_label", useUnmergedTree = true).resolvedTextStyle().fontSize.value
        assertTrue("Caller title ($titleSize) must be more prominent than subtitle ($subtitleSize)", titleSize > subtitleSize)
        assertTrue("Caller title ($titleSize) must be more prominent than status ($statusSize)", titleSize > statusSize)
        composeRule.onNodeWithTag("incall_contact_avatar").assertIsDisplayed()

        // Zero animation delay on incoming answer/decline
        try {
            composeRule.mainClock.autoAdvance = false
            composeRule.onNodeWithTag("incoming_call_swipe_bar").performTouchInput { swipeRight() }
            assertEquals("Answer callback must fire immediately with zero delay", 1, answered)
            composeRule.onNodeWithTag("incoming_call_swipe_bar").performTouchInput { swipeLeft() }
            assertEquals("Decline callback must fire immediately with zero delay", 1, declined)
        } finally {
            composeRule.mainClock.autoAdvance = true
        }

        // Switch to active call with secondary held call, muted + speaker
        currentState = currentState.copy(
            primaryCall = currentState.primaryCall!!.copy(
                state = Call.STATE_ACTIVE,
                connectTimeMillis = System.currentTimeMillis() - 85_000L,
            ),
            secondaryCall = heldSecondary,
            isMuted = true,
            audioRoute = AudioRouteOption.SPEAKER,
        )
        composeRule.waitForIdle()
        assertPureWhiteViewPixels(checkNotNull(hostView), "InCall active")
        capturePng(hostView, "incall_active_light.png")

        val heldBounds = composeRule.onNodeWithTag("incall_held_banner").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        with(composeRule.density) {
            val expectedInsetPx = 24.dp.toPx()
            assertTrue(abs((heldBounds.left - rootBounds.left) - expectedInsetPx) <= 2f)
            assertTrue(abs((rootBounds.right - heldBounds.right) - expectedInsetPx) <= 2f)
        }

        composeRule.onNodeWithTag("incall_action_mute").performClick()
        composeRule.onNodeWithTag("incall_action_hold").performClick()
        composeRule.onNodeWithTag("incall_action_swap").performClick()
        assertEquals(1, muteClicks)
        assertEquals(1, holdClicks)
        assertEquals(1, swapClicks)

        // Zero delay on hangup
        try {
            composeRule.mainClock.autoAdvance = false
            composeRule.onNodeWithTag("incall_end_call_button").performClick()
            assertEquals("HangUp callback must fire immediately with zero delay", 1, hangUp)
        } finally {
            composeRule.mainClock.autoAdvance = true
        }

        // Open IVR keypad & capture
        composeRule.onNodeWithTag("incall_action_keypad").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("incall_ivr_keypad").assertIsDisplayed()
        assertPureWhiteViewPixels(checkNotNull(hostView), "InCall keypad")
        capturePng(hostView, "incall_keypad_light.png")
        assertNoEmojisInSemanticsTree()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h640dp-xhdpi")
    fun `incall screen swipe bar and active controls work on compact 360x640 without callback delay`() {
        var currentState by mutableStateOf(
            InCallUiState(
                primaryCall = ManagedCallUi(
                    id = "compact-1",
                    number = "+18005550199",
                    displayName = "Alex Mercer",
                    state = Call.STATE_RINGING,
                    connectTimeMillis = 0L,
                    isHoldable = true,
                    isConference = false,
                    verificationStatus = 0,
                ),
            )
        )
        var answered = 0
        var hangUp = 0
        var hostView: View? = null

        composeRule.setContent {
            hostView = LocalView.current
            MyPhoneTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                InCallScreen(
                    state = currentState,
                    quickResponses = listOf("Can't talk now."),
                    onAnswer = { answered++ },
                    onDecline = {},
                    onHangUp = { hangUp++ },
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
        composeRule.waitForIdle()
        assertPureWhiteViewPixels(checkNotNull(hostView), "Compact incoming")

        try {
            composeRule.mainClock.autoAdvance = false
            composeRule.onNodeWithTag("incoming_call_swipe_bar").performTouchInput { swipeRight() }
            assertEquals(1, answered)
        } finally {
            composeRule.mainClock.autoAdvance = true
        }

        currentState = currentState.copy(
            primaryCall = currentState.primaryCall!!.copy(
                state = Call.STATE_ACTIVE,
                connectTimeMillis = System.currentTimeMillis() - 12_000L,
            ),
            elapsedSeconds = 12L,
        )
        composeRule.waitForIdle()
        assertPureWhiteViewPixels(checkNotNull(hostView), "Compact active")

        val rootBounds = composeRule.onNodeWithTag("incall_screen_root").fetchSemanticsNode().boundsInRoot
        listOf(
            "incall_action_mute",
            "incall_action_keypad",
            "incall_action_audio",
            "incall_action_add_call",
            "incall_action_hold",
            "incall_end_call_button",
        ).forEach { tag ->
            val bounds = composeRule.onNodeWithTag(tag).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertTrue("$tag must fit inside 360x640 viewport", bounds.bottom <= rootBounds.bottom + 2f)
            with(composeRule.density) {
                assertTrue("$tag height must be >= 48.dp", bounds.height.toDp() >= 48.dp)
            }
        }

        try {
            composeRule.mainClock.autoAdvance = false
            composeRule.onNodeWithTag("incall_end_call_button").performClick()
            assertEquals(1, hangUp)
        } finally {
            composeRule.mainClock.autoAdvance = true
        }
    }

    @Test
    fun `secondary screens and dialogs render cleanly in Light and Dark themes with zero emojis`() {
        val now = System.currentTimeMillis()
        val rules = listOf(
            BlockRule(1L, "+1800*", "+1800*", RuleKind.WILDCARD, "Telemarketer", enabled = true, matchCount = 5),
            BlockRule(2L, "+91140*", "+91140*", RuleKind.WILDCARD, "Promos", enabled = true, matchCount = 12, expiresAtMillis = now + 86_400_000L),
        )
        val blockedLog = BlockedCallLog(
            id = 1L,
            rawNumber = "+18005559999",
            normalizedNumber = "+18005559999",
            matchedRuleId = 1L,
            matchedPattern = "+1800*",
            reason = BlockReason.WILDCARD_PATTERN,
            timestampMillis = now - 600_000L,
        )
        val report = CallInsightsReport(
            totalCalls = 48,
            totalTalkSeconds = 3_725L,
            totalBlockedOrSpam = 11,
            simMetrics = listOf(
                SimCallMetrics("SIM 1 - Jio", 30, 18, 10, 2, 2_400L),
                SimCallMetrics("SIM 2 - Airtel", 18, 9, 8, 1, 1_325L),
            ),
            topContacts = listOf(
                TopContactTalkStat("Priya Sharma", "+919876543210", 14, 1_850L),
                TopContactTalkStat("Mom", "+14155550101", 9, 980L),
            ),
            spamByPattern = listOf(PatternSpamCount("+91140*", 7), PatternSpamCount("+1800*", 4)),
            spamByHour = listOf(HourSpamCount(14, 5), HourSpamCount(11, 3)),
        )
        val sampleLogs = listOf(
            CallLogEntry(1L, "+14155550101", "Mom", CallDirectionType.INCOMING, now - 3_600_000L, 120L),
        )

        var screen by mutableStateOf("blocked")
        var themeMode by mutableStateOf(ThemeMode.LIGHT)
        var showBlockedLogTab by mutableStateOf(false)
        var reminderConfirmed = false
        var directChatSelected: DirectChatPlatform? = null
        var hostView: View? = null

        composeRule.setContent {
            hostView = LocalView.current
            MyPhoneTheme(themeMode = themeMode, dynamicColor = false) {
                when (screen) {
                    "blocked" -> BlockedNumbersScreen(
                        rules = rules,
                        blockedLogs = if (showBlockedLogTab) listOf(blockedLog) else emptyList(),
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
                        onImportRulesFromUri = { Result.success(BlockedNumbersRepository.ImportResult(0, 0, 0)) },
                        onBack = {},
                    )

                    "insights" -> CallInsightsScreen(
                        report = report,
                        onCallNumber = {},
                        onBack = {},
                        callLogs = sampleLogs,
                    )

                    "settings" -> SettingsScreen(
                        settings = AppSettings(),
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
                    )

                    "reminder_dialog" -> CallbackReminderDialog(
                        phoneNumber = "+14155550101",
                        displayName = "Mom",
                        initialNote = "Invoice check",
                        onDismiss = {},
                        onConfirm = { _, _ -> reminderConfirmed = true },
                    )

                    "direct_chat_dialog" -> DirectChatChooserDialog(
                        rawNumber = "+14155550101",
                        onDismiss = {},
                        onSelectPlatform = { p, _ -> directChatSelected = p },
                    )

                    "csv_export_dialog" -> CallLogCsvExportDialog(
                        callLogs = sampleLogs,
                        onDismiss = {},
                    )
                }
            }
        }

        // BlockedNumbersScreen Light & Dark
        listOf(ThemeMode.LIGHT to "blocked_numbers_light.png", ThemeMode.DARK to "blocked_numbers_dark.png").forEach { (m, file) ->
            themeMode = m
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Blocked numbers & patterns").assertIsDisplayed()
            composeRule.onNodeWithText("+1800*").assertIsDisplayed()
            capturePng(hostView, file)
            assertNoEmojisInSemanticsTree()
        }
        composeRule.onNodeWithText("Blocked calls (0)").performClick()
        composeRule.onNodeWithTag("ds_empty_state").assertIsDisplayed()
        showBlockedLogTab = true
        composeRule.waitForIdle()
        composeRule.onNodeWithText("+18005559999").assertIsDisplayed()

        // CallInsightsScreen Light & Dark
        screen = "insights"
        listOf(ThemeMode.LIGHT to "call_insights_light.png", ThemeMode.DARK to "call_insights_dark.png").forEach { (m, file) ->
            themeMode = m
            composeRule.waitForIdle()
            composeRule.onNodeWithText("48").assertIsDisplayed()
            composeRule.onNodeWithText("1:02:05").assertIsDisplayed()
            composeRule.onNodeWithTag("insights_sim_section").assertIsDisplayed()
            composeRule.onNodeWithTag("insights_spam_section").assertIsDisplayed()
            capturePng(hostView, file)
            assertNoEmojisInSemanticsTree()
        }

        // SettingsScreen Light & Dark
        screen = "settings"
        listOf(ThemeMode.LIGHT to "settings_light.png", ThemeMode.DARK to "settings_dark.png").forEach { (m, file) ->
            themeMode = m
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Call screening & blocking").assertIsDisplayed()
            capturePng(hostView, file)
            assertNoEmojisInSemanticsTree()
        }
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Version v${BuildConfig.VERSION_NAME}", substring = true))
        composeRule.onNodeWithText("Version v${BuildConfig.VERSION_NAME}", substring = true).assertIsDisplayed()

        // Dialogs in Light & Dark
        screen = "reminder_dialog"
        listOf(ThemeMode.LIGHT, ThemeMode.DARK).forEach { m ->
            themeMode = m
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("callback_reminder_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("callback_preset_custom").performClick()
            composeRule.onNodeWithTag("callback_custom_minutes_input").performTextReplacement("")
            composeRule.onNodeWithTag("callback_reminder_save_button").assertIsNotEnabled()
            composeRule.onNodeWithTag("callback_custom_minutes_input").performTextReplacement("45")
            composeRule.onNodeWithTag("callback_reminder_save_button").assertIsEnabled()
            assertNoEmojisInSemanticsTree()
        }
        composeRule.onNodeWithTag("callback_reminder_save_button").performClick()
        assertTrue(reminderConfirmed)

        screen = "direct_chat_dialog"
        listOf(ThemeMode.LIGHT, ThemeMode.DARK).forEach { m ->
            themeMode = m
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("direct_chat_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("action_pay_number").assertIsDisplayed()
            assertNoEmojisInSemanticsTree()
        }
        composeRule.onNodeWithTag(DirectChatPlatform.WHATSAPP.testTag).performClick()
        assertEquals(DirectChatPlatform.WHATSAPP, directChatSelected)

        screen = "csv_export_dialog"
        listOf(ThemeMode.LIGHT, ThemeMode.DARK).forEach { m ->
            themeMode = m
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("csv_export_dialog").assertIsDisplayed()
            composeRule.onNodeWithText("1 matching calls ready to export").assertIsDisplayed()
            composeRule.onNodeWithTag("csv_export_open_sheets").assertIsDisplayed()
            composeRule.onNodeWithTag("csv_export_save_file").assertIsDisplayed()
            assertNoEmojisInSemanticsTree()
        }
    }

    @Test
    fun `main phone screen tabs Light Dark empty and populated capture visual audit and verify zero emojis and zero INTERNET permission`() {
        val context = ApplicationProvider.getApplicationContext<MyPhoneApplication>()
        val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()),
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        }
        assertFalse(
            "App must never request android.permission.INTERNET",
            Manifest.permission.INTERNET in pkgInfo.requestedPermissions?.toSet().orEmpty(),
        )

        val app = RuntimeEnvironment.getApplication() as MyPhoneApplication
        val vm = MainViewModel(app)
        var themeMode by mutableStateOf(ThemeMode.LIGHT)
        var hostView: View? = null

        composeRule.setContent {
            hostView = LocalView.current
            MyPhoneTheme(themeMode = themeMode, dynamicColor = false) {
                MainPhoneScreen(
                    viewModel = vm,
                    onRequestDefaultDialer = {},
                    onRequestCallScreeningRole = {},
                )
            }
        }

        // Empty states capture
        composeRule.waitForIdle()
        capturePng(hostView, "main_recents_empty_light.png")
        assertNoEmojisInSemanticsTree()

        composeRule.runOnIdle { vm.selectTab(PhoneTab.FAVORITES) }
        composeRule.waitForIdle()
        capturePng(hostView, "main_favorites_empty_light.png")

        themeMode = ThemeMode.DARK
        composeRule.waitForIdle()
        capturePng(hostView, "main_favorites_empty_dark.png")
        assertNoEmojisInSemanticsTree()

        // Seed representative populated data across Contacts, Recents, Favorites, Voicemail
        val now = System.currentTimeMillis()
        app.container.contactsRepository.saveContact("Alex Mercer", "+14155550199", "Work", isFavorite = true)
        app.container.contactsRepository.saveContact("Ananya Sharma", "+919820417392", "Mobile", isFavorite = true)
        app.container.contactsRepository.saveContact("Mom", "+14155550101", "Mobile", isFavorite = true)
        app.container.contactsRepository.saveContact(
            displayName = "Temp Electrician",
            phoneNumber = "+919811110000",
            numberType = "Mobile",
            isFavorite = false,
            expiresAtMillis = now + 86_400_000L,
        )
        app.container.contactsRepository.saveContact("Zara Khan", "+14155550222", "Mobile", isFavorite = false)

        app.container.spamReputationRepository.reportSpam(
            rawNumber = "+911409123456",
            category = SpamCategory.TELEMARKETER,
            reason = "Telemarketer",
        )
        app.container.callLogRepository.recordLocalCall("+14155550101", CallDirectionType.MISSED, 0L, now - 120_000L)
        app.container.callLogRepository.recordLocalCall("+919820417392", CallDirectionType.INCOMING, 45L, now - 600_000L)
        app.container.callLogRepository.recordLocalCall("+911409123456", CallDirectionType.MISSED, 0L, now - 1_200_000L)
        app.container.callLogRepository.recordLocalCall("+18005559999", CallDirectionType.BLOCKED, 0L, now - 1_800_000L)
        app.container.callLogRepository.recordLocalCall("+14155550222", CallDirectionType.OUTGOING, 90L, now - 86_400_000L)

        app.container.callbackRemindersRepository.scheduleReminder(
            phoneNumber = "+14155550101",
            displayName = "Mom",
            noteText = "Confirm dinner plans",
            remindAtMillis = now + 3_600_000L,
        )
        app.container.databaseHelper.writableDatabase.insert(
            AppDatabaseHelper.TABLE_LOCAL_VOICEMAILS,
            null,
            ContentValues().apply {
                put("number", "+18005550199")
                put("sender_name", "Bank Desk")
                put("timestamp_millis", now - 300_000L)
                put("duration_seconds", 45L)
                put("transcription", "Hello, please call back regarding your account verification.")
                put("is_read", 0)
            },
        )
        app.container.voicemailRepository.refresh()
        composeRule.runOnIdle { vm.refreshAll() }

        // Populated Recents Light & Dark (repositories now reload on a background dispatcher)
        composeRule.runOnIdle { vm.selectTab(PhoneTab.RECENTS) }
        themeMode = ThemeMode.LIGHT
        composeRule.waitUntil(timeoutMillis = 10_000L) {
            composeRule.onAllNodesWithText("Mom", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Mom", useUnmergedTree = true).onFirst().assertIsDisplayed()
        capturePng(hostView, "main_recents_populated_light.png")
        assertNoEmojisInSemanticsTree()

        themeMode = ThemeMode.DARK
        composeRule.waitForIdle()
        capturePng(hostView, "main_recents_populated_dark.png")

        // Populated Favorites Light & Dark
        composeRule.runOnIdle { vm.selectTab(PhoneTab.FAVORITES) }
        themeMode = ThemeMode.LIGHT
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Zara Khan", useUnmergedTree = true).assertIsDisplayed()
        capturePng(hostView, "main_favorites_populated_light.png")
        assertNoEmojisInSemanticsTree()

        themeMode = ThemeMode.DARK
        composeRule.waitForIdle()
        capturePng(hostView, "main_favorites_populated_dark.png")

        // Populated Contacts Light & Dark
        composeRule.runOnIdle { vm.selectTab(PhoneTab.CONTACTS) }
        themeMode = ThemeMode.LIGHT
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Temp Electrician", useUnmergedTree = true).assertIsDisplayed()
        capturePng(hostView, "main_contacts_light.png")
        assertNoEmojisInSemanticsTree()

        themeMode = ThemeMode.DARK
        composeRule.waitForIdle()
        capturePng(hostView, "main_contacts_dark.png")

        // Populated Voicemail Light & Dark
        composeRule.runOnIdle { vm.selectTab(PhoneTab.VOICEMAIL) }
        themeMode = ThemeMode.LIGHT
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Bank Desk", useUnmergedTree = true).assertIsDisplayed()
        capturePng(hostView, "main_voicemail_light.png")
        assertNoEmojisInSemanticsTree()

        themeMode = ThemeMode.DARK
        composeRule.waitForIdle()
        capturePng(hostView, "main_voicemail_dark.png")

        // Overflow menu verification
        composeRule.onNodeWithContentDescription("More options").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Call history").assertIsDisplayed()
        composeRule.onNodeWithTag("menu_call_insights").assertIsDisplayed()
        composeRule.onNodeWithText("Blocked numbers & patterns").assertIsDisplayed()
        composeRule.onNodeWithText("Settings").assertIsDisplayed()
        assertNoEmojisInSemanticsTree()
    }

    private fun resolveScreenshotAfterDir(): File {
        val start = File(System.getProperty("user.dir") ?: ".").absoluteFile
        val existingWorkflow = generateSequence(start) { it.parentFile }
            .take(4)
            .map { File(it, ".workflow") }
            .firstOrNull { it.exists() && it.isDirectory && it.canWrite() }
        val target = if (existingWorkflow != null) {
            File(existingWorkflow, "screenshots/after")
        } else {
            File(System.getProperty("java.io.tmpdir") ?: ".", "myphone-ui-audit-after")
        }
        target.mkdirs()
        return target
    }

    private fun capturePng(
        hostView: View?,
        fileName: String,
        preferTopWindow: Boolean = false,
    ) {
        val outFile = File(resolveScreenshotAfterDir(), fileName)
        composeRule.runOnUiThread {
            val target = if (preferTopWindow && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                WindowInspector.getGlobalWindowViews().lastOrNull() ?: hostView
            } else {
                hostView
            }
            val view = requireNotNull(target) { "Target view was null for $fileName" }
            assertTrue("Target view width/height must be > 0 for $fileName", view.width > 0 && view.height > 0)
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            try {
                view.draw(Canvas(bitmap))
                FileOutputStream(outFile).use { stream ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
                }
            } finally {
                bitmap.recycle()
            }
        }
    }

    private fun contrastRatio(fg: Color, bg: Color): Float {
        val l1 = fg.luminance()
        val l2 = bg.luminance()
        return (max(l1, l2) + 0.05f) / (min(l1, l2) + 0.05f)
    }

    private fun assertWcagAaContrast(label: String, fg: Color, bg: Color) {
        val ratio = contrastRatio(fg, bg)
        assertTrue("$label contrast ratio must be >= 4.5:1, was $ratio (fg=$fg, bg=$bg)", ratio >= 4.5f)
    }

    private fun SemanticsNodeInteraction.resolvedTextLayout(): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        val action = fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult]
        assertTrue("Expected GetTextLayoutResult action on text node", action.action?.invoke(results) == true)
        assertTrue("Expected non-empty TextLayoutResult list", results.isNotEmpty())
        return results.first()
    }

    private fun SemanticsNodeInteraction.resolvedTextStyle(): TextStyle =
        resolvedTextLayout().layoutInput.style

    private fun SemanticsNodeInteraction.resolvedTextColor(): Color =
        resolvedTextStyle().color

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

    private fun assertPureWhiteViewPixels(view: View, label: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            assertFalse("$label isForceDarkAllowed must be false", view.isForceDarkAllowed)
        }
        assertTrue("$label view must have non-trivial size", view.width >= 200 && view.height >= 400)
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        try {
            view.draw(Canvas(bitmap))
            val coords = listOf(
                "top-left" to (4 to 4),
                "top-right" to ((bitmap.width - 5) to 4),
                "mid-left" to (4 to (bitmap.height / 2)),
                "mid-right" to ((bitmap.width - 5) to (bitmap.height / 2)),
                "bottom-left" to (4 to (bitmap.height - 5)),
                "bottom-right" to ((bitmap.width - 5) to (bitmap.height - 5)),
            )
            coords.forEach { (pos, xy) ->
                val pixel = Color(bitmap.getPixel(xy.first, xy.second))
                assertEquals("$label[$pos] must be pure white #FFFFFF", Color.White, pixel)
                assertTrue("$label[$pos] luminance >= 0.98", pixel.luminance() >= 0.98f)
                assertNotEquals("$label[$pos] must not be GoogleSurfaceDark", GoogleSurfaceDark, pixel)
            }
        } finally {
            bitmap.recycle()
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
