package com.myphone.dialer.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.pm.PackageManager
import android.os.Build
import android.telecom.Call
import android.view.View
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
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
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.BuildConfig
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.R
import com.myphone.dialer.data.AddRuleResult
import com.myphone.dialer.data.AppSettings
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
import com.myphone.dialer.domain.blocking.BlockDecision
import com.myphone.dialer.domain.blocking.BlockRule
import com.myphone.dialer.domain.blocking.RuleKind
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
import com.myphone.dialer.domain.spam.SpamCategory
import com.myphone.dialer.domain.spam.SpamVerdict
import com.myphone.dialer.telecom.CallManager
import com.myphone.dialer.telecom.InCallUiState
import com.myphone.dialer.telecom.ManagedCallUi
import com.myphone.dialer.ui.blocking.BlockedNumbersScreen
import com.myphone.dialer.ui.components.ContactAvatar
import com.myphone.dialer.ui.dialpad.DialpadSheet
import com.myphone.dialer.ui.incall.InCallScreen
import com.myphone.dialer.ui.insights.CallInsightsScreen
import com.myphone.dialer.ui.settings.SettingsScreen
import com.myphone.dialer.ui.tabs.ContactDetailSheet
import com.myphone.dialer.ui.tabs.ContactsScreen
import com.myphone.dialer.ui.tabs.FavoritesScreen
import com.myphone.dialer.ui.tabs.RecentsScreen
import com.myphone.dialer.ui.tabs.VoicemailScreen
import com.myphone.dialer.ui.theme.AppFontFamily
import com.myphone.dialer.ui.theme.AvatarPalette
import com.myphone.dialer.ui.theme.DialKeySublabelStyle
import com.myphone.dialer.ui.theme.GoogleSurfaceContainerHighestDark
import com.myphone.dialer.ui.theme.GoogleSurfaceContainerHighestLight
import com.myphone.dialer.ui.theme.GoogleSurfaceContainerLowestDark
import com.myphone.dialer.ui.theme.GoogleSurfaceContainerLowestLight
import com.myphone.dialer.ui.theme.InCallBackgroundBottom
import com.myphone.dialer.ui.theme.InCallBackgroundMiddle
import com.myphone.dialer.ui.theme.InCallBackgroundTop
import com.myphone.dialer.ui.theme.InCallOnBackground
import com.myphone.dialer.ui.theme.InCallOnBackgroundSecondary
import com.myphone.dialer.ui.theme.InCallStatusAccent
import com.myphone.dialer.ui.theme.InCallSwipePuckContainer
import com.myphone.dialer.ui.theme.MyPhoneShapes
import com.myphone.dialer.ui.theme.MyPhoneTheme
import com.myphone.dialer.ui.theme.MyPhoneTypography
import com.myphone.dialer.ui.theme.SectionOverlineStyle
import com.myphone.dialer.ui.theme.TabularDialKeyStyle
import com.myphone.dialer.ui.theme.TabularDisplayStyle
import com.myphone.dialer.ui.theme.TabularFontFeature
import com.myphone.dialer.ui.theme.TabularLabelStyle
import com.myphone.dialer.ui.theme.TabularNumeralStyle
import com.myphone.dialer.ui.theme.TabularStatHeroStyle
import com.myphone.dialer.ui.theme.Typography
import com.myphone.dialer.ui.theme.myPhoneCardBorder
import com.myphone.dialer.ui.theme.withTabularNumerals
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
class TypographyAndUiPolishTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `MyPhoneTypography defines complete M3 hierarchy and offline tnum tabular numeral styles`() {
        assertSame(MyPhoneTypography, Typography)
        assertEquals("tnum", TabularFontFeature)

        val allSlots = listOf(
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
        allSlots.forEach { slot ->
            assertEquals(AppFontFamily, slot.fontFamily)
            assertTrue(
                "lineHeight (${slot.lineHeight}) must exceed fontSize (${slot.fontSize})",
                slot.lineHeight.value > slot.fontSize.value,
            )
        }

        // Scale hierarchy checks
        assertTrue(MyPhoneTypography.displayLarge.fontSize > MyPhoneTypography.displayMedium.fontSize)
        assertTrue(MyPhoneTypography.displayMedium.fontSize > MyPhoneTypography.displaySmall.fontSize)
        assertTrue(MyPhoneTypography.displaySmall.fontSize > MyPhoneTypography.headlineLarge.fontSize)
        assertTrue(MyPhoneTypography.headlineLarge.fontSize > MyPhoneTypography.headlineMedium.fontSize)
        assertTrue(MyPhoneTypography.headlineMedium.fontSize > MyPhoneTypography.headlineSmall.fontSize)
        assertTrue(MyPhoneTypography.headlineSmall.fontSize > MyPhoneTypography.titleLarge.fontSize)
        assertTrue(MyPhoneTypography.titleLarge.fontSize > MyPhoneTypography.titleMedium.fontSize)
        assertTrue(MyPhoneTypography.titleMedium.fontSize > MyPhoneTypography.titleSmall.fontSize)
        assertTrue(MyPhoneTypography.bodyLarge.fontSize > MyPhoneTypography.bodyMedium.fontSize)
        assertTrue(MyPhoneTypography.bodyMedium.fontSize > MyPhoneTypography.bodySmall.fontSize)
        assertTrue(MyPhoneTypography.labelLarge.fontSize > MyPhoneTypography.labelMedium.fontSize)
        assertTrue(MyPhoneTypography.labelMedium.fontSize > MyPhoneTypography.labelSmall.fontSize)

        // Tight negative tracking on display/headline/titleLarge and generous body line heights
        assertTrue(MyPhoneTypography.displayLarge.letterSpacing.value < 0f)
        assertTrue(MyPhoneTypography.headlineMedium.letterSpacing.value < 0f)
        assertTrue(MyPhoneTypography.titleLarge.letterSpacing.value < 0f)
        assertEquals(24.sp, MyPhoneTypography.bodyLarge.lineHeight)
        assertEquals(21.sp, MyPhoneTypography.bodyMedium.lineHeight)
        assertEquals(17.sp, MyPhoneTypography.bodySmall.lineHeight)

        // Tabular helper and specialized styles
        val modified = MyPhoneTypography.titleMedium.withTabularNumerals()
        assertEquals(TabularFontFeature, modified.fontFeatureSettings)
        assertEquals(MyPhoneTypography.titleMedium.fontSize, modified.fontSize)

        listOf(
            TabularDisplayStyle,
            TabularDialKeyStyle,
            TabularNumeralStyle,
            TabularLabelStyle,
            TabularStatHeroStyle,
        ).forEach { style ->
            assertEquals(AppFontFamily, style.fontFamily)
            assertEquals(TabularFontFeature, style.fontFeatureSettings)
        }

        assertEquals(34.sp, TabularDisplayStyle.fontSize)
        assertEquals(27.sp, TabularDialKeyStyle.fontSize)
        assertEquals(16.sp, TabularNumeralStyle.fontSize)
        assertEquals(12.sp, TabularLabelStyle.fontSize)
        assertEquals(24.sp, TabularStatHeroStyle.fontSize)
        assertEquals(FontWeight.Bold, TabularStatHeroStyle.fontWeight)

        assertEquals(AppFontFamily, SectionOverlineStyle.fontFamily)
        assertEquals(FontWeight.SemiBold, SectionOverlineStyle.fontWeight)
        assertEquals(0.2.sp, SectionOverlineStyle.letterSpacing)

        assertEquals(AppFontFamily, DialKeySublabelStyle.fontFamily)
        assertEquals(10.5.sp, DialKeySublabelStyle.fontSize)
        assertEquals(1.4.sp, DialKeySublabelStyle.letterSpacing)
    }

    @Test
    fun `MyPhoneShapes, Color tokens, and MyPhoneTheme wire Light and Dark surface hierarchy`() {
        assertEquals(9, AvatarPalette.size)
        assertEquals(Color.White, InCallBackgroundTop)
        assertEquals(Color.White, InCallBackgroundMiddle)
        assertEquals(Color.White, InCallBackgroundBottom)
        assertEquals(Color.White, InCallSwipePuckContainer)

        var themeMode by mutableStateOf(ThemeMode.LIGHT)
        var capturedTypography: androidx.compose.material3.Typography? = null
        var capturedShapes: androidx.compose.material3.Shapes? = null
        var capturedLowest: Color? = null
        var capturedHighest: Color? = null
        var capturedOutlineVariant: Color? = null
        var capturedBorderWidthDp = 0f
        var capturedBorderColor: Color? = null

        composeRule.setContent {
            MyPhoneTheme(themeMode = themeMode, dynamicColor = false) {
                capturedTypography = MaterialTheme.typography
                capturedShapes = MaterialTheme.shapes
                capturedLowest = MaterialTheme.colorScheme.surfaceContainerLowest
                capturedHighest = MaterialTheme.colorScheme.surfaceContainerHighest
                capturedOutlineVariant = MaterialTheme.colorScheme.outlineVariant
                val border = myPhoneCardBorder()
                capturedBorderWidthDp = border.width.value
                capturedBorderColor = (border.brush as SolidColor).value
                Text("Theme probe")
            }
        }

        assertEquals(MyPhoneTypography, capturedTypography)
        assertEquals(MyPhoneShapes, capturedShapes)
        assertEquals(GoogleSurfaceContainerLowestLight, capturedLowest)
        assertEquals(GoogleSurfaceContainerHighestLight, capturedHighest)
        assertEquals(1f, capturedBorderWidthDp, 0.01f)
        val lightOutline = checkNotNull(capturedOutlineVariant)
        assertEquals(lightOutline.copy(alpha = 0.4f), capturedBorderColor)

        themeMode = ThemeMode.DARK
        composeRule.waitForIdle()

        assertEquals(MyPhoneTypography, capturedTypography)
        assertEquals(MyPhoneShapes, capturedShapes)
        assertEquals(GoogleSurfaceContainerLowestDark, capturedLowest)
        assertEquals(GoogleSurfaceContainerHighestDark, capturedHighest)
        val darkOutline = checkNotNull(capturedOutlineVariant)
        assertEquals(darkOutline.copy(alpha = 0.4f), capturedBorderColor)
    }

    @Test
    fun `AndroidManifest retains zero INTERNET permission for 100 percent offline rendering`() {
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
        val requested = pkgInfo.requestedPermissions?.toSet().orEmpty()
        assertFalse("App must never request INTERNET permission", Manifest.permission.INTERNET in requested)
        assertEquals("MyPhone", context.getString(R.string.app_name))
    }

    @Test
    fun `ContactAvatar renders scaled monograms, fallback icon, and blocked badge in Light and Dark themes`() {
        var themeMode by mutableStateOf(ThemeMode.LIGHT)
        composeRule.setContent {
            MyPhoneTheme(themeMode = themeMode, dynamicColor = false) {
                Column {
                    ContactAvatar(displayName = "Alice", number = "+14155550101", size = 36.dp)
                    ContactAvatar(displayName = "dinshaw", number = "+919820417392", size = 56.dp)
                    ContactAvatar(displayName = null, number = "+18005550199", size = 88.dp)
                    ContactAvatar(displayName = "Spammer", number = "+911400000001", isBlocked = true, size = 44.dp)
                }
            }
        }

        listOf(ThemeMode.LIGHT, ThemeMode.DARK).forEach { mode ->
            themeMode = mode
            composeRule.waitForIdle()

            val aliceStyle = composeRule.onNodeWithText("A", useUnmergedTree = true)
                .assertIsDisplayed()
                .resolvedTextStyle()
            assertEquals(FontWeight.SemiBold, aliceStyle.fontWeight)
            assertEquals((36f * 0.41f).sp, aliceStyle.fontSize)
            assertEquals((-0.2).sp, aliceStyle.letterSpacing)

            val dinshawStyle = composeRule.onNodeWithText("D", useUnmergedTree = true)
                .assertIsDisplayed()
                .resolvedTextStyle()
            assertEquals(FontWeight.SemiBold, dinshawStyle.fontWeight)
            assertEquals((56f * 0.41f).sp, dinshawStyle.fontSize)

            composeRule.onNodeWithContentDescription("Blocked").assertIsDisplayed()
        }
    }

    @Test
    fun `MainPhoneScreen renders polished search pill, tabular version badge, active-call banner, and NavigationBar in Light and Dark themes`() {
        val app = RuntimeEnvironment.getApplication() as MyPhoneApplication
        val vm = MainViewModel(app)
        val uiStateField = CallManager::class.java.getDeclaredField("_uiState").apply {
            isAccessible = true
        }
        @Suppress("UNCHECKED_CAST")
        val mutableCallUiState = uiStateField.get(CallManager) as MutableStateFlow<InCallUiState>
        val previousUiState = mutableCallUiState.value
        var themeMode by mutableStateOf(ThemeMode.LIGHT)

        try {
            mutableCallUiState.value = InCallUiState(
                primaryCall = ManagedCallUi(
                    id = "polish-active-1",
                    number = "+14155550101",
                    displayName = "Mom",
                    state = Call.STATE_ACTIVE,
                    connectTimeMillis = System.currentTimeMillis() - 15_000L,
                    isHoldable = true,
                    isConference = false,
                    verificationStatus = 0,
                ),
            )

            composeRule.setContent {
                MyPhoneTheme(themeMode = themeMode, dynamicColor = false) {
                    MainPhoneScreen(
                        viewModel = vm,
                        onRequestDefaultDialer = {},
                        onRequestCallScreeningRole = {},
                    )
                }
            }

            listOf(ThemeMode.LIGHT, ThemeMode.DARK).forEach { mode ->
                themeMode = mode
                composeRule.waitForIdle()

                composeRule.onNodeWithText("Search all & actions").assertIsDisplayed()
                val versionStyle = composeRule.onNodeWithText("v${BuildConfig.VERSION_NAME}", useUnmergedTree = true)
                    .assertIsDisplayed()
                    .resolvedTextStyle()
                assertNumeralStyled(versionStyle.fontFeatureSettings)

                val bannerStyle = composeRule.onNodeWithText("Tap to return to active call • Mom", useUnmergedTree = true)
                    .assertIsDisplayed()
                    .resolvedTextStyle()
                assertNumeralStyled(bannerStyle.fontFeatureSettings)

                composeRule.onNodeWithText("Set default").assertIsDisplayed()
                composeRule.onNodeWithText("Favorites").assertIsDisplayed()
                composeRule.onNodeWithText("Recents").assertIsDisplayed()
                composeRule.onAllNodesWithText("Contacts").assertCountEquals(2)
                composeRule.onNodeWithText("Voicemail").assertIsDisplayed()
            }
        } finally {
            mutableCallUiState.value = previousUiState
        }
    }

    @Test
    fun `BlockedNumbersScreen Tab 0 keeps header and rule rows visible in initial 411x914 viewport across Light and Dark themes`() {
        val rules = listOf(
            BlockRule(
                id = 1L,
                rawPattern = "+1800*",
                normalizedPattern = "+1800*",
                kind = RuleKind.WILDCARD,
                label = "Telemarketer",
                matchCount = 3,
                enabled = true,
            ),
            BlockRule(
                id = 2L,
                rawPattern = "+14155550101",
                normalizedPattern = "+14155550101",
                kind = RuleKind.EXACT,
                label = "Spammer",
                matchCount = 1,
                enabled = true,
            ),
        )
        var themeMode by mutableStateOf(ThemeMode.LIGHT)

        composeRule.setContent {
            MyPhoneTheme(themeMode = themeMode, dynamicColor = false) {
                BlockedNumbersScreen(
                    rules = rules,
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
                    onImportRulesFromUri = { Result.success(BlockedNumbersRepository.ImportResult(0, 0, 0)) },
                    onBack = {},
                )
            }
        }

        listOf(ThemeMode.LIGHT, ThemeMode.DARK).forEach { mode ->
            themeMode = mode
            composeRule.waitForIdle()

            // Must be visible in initial viewport WITHOUT scrolling
            composeRule.onNodeWithText("Blocked numbers & patterns").assertIsDisplayed()
            val patternStyle = composeRule.onNodeWithText("+1800*", useUnmergedTree = true)
                .assertIsDisplayed()
                .resolvedTextStyle()
            assertEquals(FontFamily.Monospace, patternStyle.fontFamily)
            assertNumeralStyled(patternStyle.fontFeatureSettings)

            composeRule.onNodeWithText("WILDCARD").assertIsDisplayed()
            val metaStyle = composeRule.onNodeWithText("Telemarketer • Blocked 3×", useUnmergedTree = true)
                .assertIsDisplayed()
                .resolvedTextStyle()
            assertNumeralStyled(metaStyle.fontFeatureSettings)
        }
    }

    @Test
    fun `FavoritesScreen, RecentsScreen, ContactsScreen, ContactDetailSheet, and VoicemailScreen apply modern typography and tabular numerals`() {
        val now = System.currentTimeMillis()
        val fav = PhoneContact(
            id = 1L,
            displayName = "Mom",
            phones = listOf(ContactPhone("+14155550101", "Mobile")),
            isFavorite = true,
        )
        val freq = PhoneContact(
            id = 2L,
            displayName = "Zara",
            phones = listOf(ContactPhone("+14155550199", "Work")),
            isFavorite = false,
            expiresAtMillis = now + 86_400_000L,
        )
        val statuses = mapOf(
            1L to StayInTouchStatus(
                cadence = StayInTouchCadence.EVERY_7_DAYS,
                lastContactedMillis = now - 9L * 86_400_000L,
                daysSinceLastCall = 9,
                isOverdue = true,
            ),
        )
        val todayEntry = CallLogEntry(
            id = 10L,
            number = "+14155550101",
            cachedName = "Mom",
            type = CallDirectionType.MISSED,
            timestampMillis = now,
            numberLabel = "Mobile",
            simLabel = "SIM 1",
            note = "Call back after 5pm",
        )
        val yesterdayEntry = CallLogEntry(
            id = 11L,
            number = "+18005550199",
            cachedName = null,
            type = CallDirectionType.INCOMING,
            timestampMillis = now - 86_400_000L,
            spamVerdict = SpamVerdict.HIGH_CONFIDENCE_SPAM,
            spamCategory = SpamCategory.TELEMARKETER,
        )
        val olderEntry = CallLogEntry(
            id = 12L,
            number = "+14155550222",
            cachedName = "Zara",
            type = CallDirectionType.OUTGOING,
            timestampMillis = now - 4L * 86_400_000L,
        )
        val groupedCalls = listOf(
            GroupedCallLogItem(todayEntry, listOf(todayEntry), count = 1, dayBucket = DayBucket.TODAY),
            GroupedCallLogItem(yesterdayEntry, listOf(yesterdayEntry), count = 1, dayBucket = DayBucket.YESTERDAY),
            GroupedCallLogItem(olderEntry, listOf(olderEntry), count = 1, dayBucket = DayBucket.OLDER),
        )
        val reminder = CallbackReminder(
            id = 77L,
            phoneKey = "+14155550101",
            phoneNumber = "+14155550101",
            displayName = "Mom",
            noteText = "Invoice check",
            remindAtMillis = now + 3_600_000L,
            createdAtMillis = now,
            updatedAtMillis = now,
        )
        val vmItem = VoicemailItem(
            id = 5L,
            number = "+14155550101",
            senderName = "Bank Desk",
            timestampMillis = now,
            durationSeconds = 45L,
            transcription = "Please call back regarding your account.",
            isRead = false,
            isLocalOnly = true,
            contentUriString = null,
        )

        var screenMode by mutableStateOf("favorites")
        var themeMode by mutableStateOf(ThemeMode.LIGHT)

        composeRule.setContent {
            MyPhoneTheme(themeMode = themeMode, dynamicColor = false) {
                when (screenMode) {
                    "favorites" -> FavoritesScreen(
                        contacts = listOf(fav, freq),
                        frequentContacts = listOf(freq),
                        onCallNumber = {},
                        onToggleFavorite = {},
                        onOpenContactDetail = {},
                        stayInTouchStatuses = statuses,
                        onSelectStayInTouchCadence = { _, _ -> },
                    )

                    "recents" -> RecentsScreen(
                        groupedCalls = groupedCalls,
                        activeFilter = RecentsFilter.ALL,
                        onSelectFilter = {},
                        onCallNumber = {},
                        onMessageNumber = {},
                        onEditBeforeCall = {},
                        onCreateContact = {},
                        onBlockWithPattern = {},
                        onDeleteCallEntry = {},
                        onLaunchDirectChat = { _, _ -> },
                        activeReminders = listOf(reminder),
                        onScheduleReminder = { _, _, _, _ -> },
                    )

                    "contacts" -> ContactsScreen(
                        contacts = listOf(fav, freq),
                        sortOrder = ContactSortOrder.FIRST_NAME,
                        onCreateContact = {},
                        onOpenContactDetail = {},
                        onCallNumber = {},
                    )

                    "detail" -> ContactDetailSheet(
                        contact = fav,
                        recentCalls = listOf(todayEntry),
                        isBlocked = false,
                        onDismiss = {},
                        onToggleFavorite = {},
                        onCallNumber = {},
                        onMessageNumber = {},
                        onEdit = {},
                        onBlockOrUnblock = {},
                        onDelete = {},
                        ivrShortcuts = listOf(IvrShortcut(1L, "+14155550101", "Billing", "*91#2")),
                        preferredSimLabel = "SIM 1",
                        onSelectPreferredSim = {},
                        onSelectStayInTouchCadence = null,
                    )

                    "detail_cadence" -> ContactDetailSheet(
                        contact = fav,
                        recentCalls = emptyList(),
                        isBlocked = false,
                        onDismiss = {},
                        onToggleFavorite = {},
                        onCallNumber = {},
                        onMessageNumber = {},
                        onEdit = {},
                        onBlockOrUnblock = {},
                        onDelete = {},
                        stayInTouchCadence = StayInTouchCadence.EVERY_7_DAYS,
                        onSelectStayInTouchCadence = {},
                    )

                    "voicemail" -> VoicemailScreen(
                        voicemails = listOf(vmItem),
                        voicemailNumber = "*86",
                        onCallVoicemail = {},
                        onCallNumber = {},
                        onMarkRead = {},
                        onDeleteVoicemail = {},
                    )
                }
            }
        }

        // Favorites
        composeRule.onNodeWithText("Favorites").assertIsDisplayed()
        composeRule.onNodeWithText("Frequents").assertIsDisplayed()
        val overdueStyle = composeRule.onNodeWithText("9d ago", useUnmergedTree = true)
            .assertIsDisplayed()
            .resolvedTextStyle()
        assertNumeralStyled(overdueStyle.fontFeatureSettings)
        val freqNumStyle = composeRule.onNodeWithText("+1 (415) 555-0199", useUnmergedTree = true)
            .assertIsDisplayed()
            .resolvedTextStyle()
        assertNumeralStyled(freqNumStyle.fontFeatureSettings)

        // Recents (Dark theme check too)
        themeMode = ThemeMode.DARK
        screenMode = "recents"
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("recents_filter_chip_all").assertIsDisplayed()
        composeRule.onNodeWithTag("recents_filter_chip_missed").assertIsDisplayed()
        composeRule.onNodeWithTag("recents_filter_chip_contacts").assertIsDisplayed()
        composeRule.onNodeWithTag("recents_filter_chip_spam").assertIsDisplayed()
        composeRule.onNodeWithTag("recents_filter_chip_non_spam").assertIsDisplayed()
        composeRule.onNodeWithTag("recents_filter_chip_blocked").assertIsDisplayed()
        composeRule.onNodeWithTag("recents_active_reminders_section").assertIsDisplayed()
        composeRule.onNodeWithText("Today").assertIsDisplayed()
        // The day header comes first; rows show "Yesterday" as their time too.
        composeRule.onAllNodesWithText("Yesterday").onFirst().assertIsDisplayed()
        composeRule.onNodeWithText("Older").assertIsDisplayed()
        val simStyle = composeRule.onNodeWithText("SIM 1", useUnmergedTree = true)
            .assertIsDisplayed()
            .resolvedTextStyle()
        assertNumeralStyled(simStyle.fontFeatureSettings)
        composeRule.onNodeWithTag("recent_sim_badge_10", useUnmergedTree = true).performClick()
        composeRule.onNodeWithTag("recents_actions_modal_card").assertIsDisplayed()
        composeRule.onNodeWithTag("recent_direct_chat_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("recent_remind_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("recents_actions_modal_close").performClick()

        // Contacts
        screenMode = "contacts"
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Create new contact").assertIsDisplayed()
        composeRule.onAllNodesWithText("M", useUnmergedTree = true).assertCountEquals(2)
        composeRule.onAllNodesWithText("Z", useUnmergedTree = true).assertCountEquals(2)
        val contactNumStyle = composeRule.onNodeWithText("+1 (415) 555-0101", useUnmergedTree = true)
            .assertIsDisplayed()
            .resolvedTextStyle()
        assertNumeralStyled(contactNumStyle.fontFeatureSettings)
        composeRule.onNodeWithTag("contact_expiry_badge_2", useUnmergedTree = true).assertIsDisplayed()

        // ContactDetailSheet
        screenMode = "detail"
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("contact_share_qr_button").assertIsDisplayed()
        val detailNumStyle = composeRule.onNodeWithText("+1 (415) 555-0101", useUnmergedTree = true)
            .assertIsDisplayed()
            .resolvedTextStyle()
        assertNumeralStyled(detailNumStyle.fontFeatureSettings)
        composeRule.onNodeWithTag("contact_preferred_sim_row").assertIsDisplayed()
        composeRule.onNodeWithTag("contact_ivr_item_1").assertIsDisplayed()
        val ivrStyle = composeRule.onNodeWithText("*91#2", useUnmergedTree = true)
            .assertIsDisplayed()
            .resolvedTextStyle()
        assertEquals(FontFamily.Monospace, ivrStyle.fontFamily)
        assertNumeralStyled(ivrStyle.fontFeatureSettings)

        screenMode = "detail_cadence"
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("contact_stay_in_touch_row").assertIsDisplayed()
        composeRule.onNodeWithTag("contact_cadence_chip_7").assertIsDisplayed()

        // Voicemail
        screenMode = "voicemail"
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Voicemails").assertIsDisplayed()
        composeRule.onNodeWithTag("voicemail_audio_route_toggle").assertIsDisplayed()
        val dialVmStyle = composeRule.onNodeWithText("Dial *86", useUnmergedTree = true)
            .assertIsDisplayed()
            .resolvedTextStyle()
        assertNumeralStyled(dialVmStyle.fontFeatureSettings)
        val senderStyle = composeRule.onNodeWithText("Bank Desk", useUnmergedTree = true)
            .assertIsDisplayed()
            .resolvedTextStyle()
        assertNumeralStyled(senderStyle.fontFeatureSettings)
        val transcriptionStyle = composeRule.onNodeWithText("Please call back regarding your account.", useUnmergedTree = true)
            .assertIsDisplayed()
            .resolvedTextStyle()
        assertEquals(21.sp, transcriptionStyle.lineHeight)
    }

    @Test
    fun `SettingsScreen and CallInsightsScreen render grouped cards, progress indicators, and tabular metrics`() {
        val report = CallInsightsReport(
            totalCalls = 12,
            totalTalkSeconds = 754L,
            totalBlockedOrSpam = 4,
            simMetrics = listOf(
                SimCallMetrics("SIM 1 - Jio", 7, 4, 3, 0, 500L),
                SimCallMetrics("SIM 2 - Airtel", 5, 2, 2, 1, 254L),
            ),
            topContacts = listOf(
                TopContactTalkStat("Mom", "+14155550101", 5, 400L),
            ),
            spamByPattern = listOf(PatternSpamCount("+91140*", 3)),
            spamByHour = listOf(HourSpamCount(14, 2)),
        )
        var mode by mutableStateOf("insights")
        var themeMode by mutableStateOf(ThemeMode.LIGHT)

        composeRule.setContent {
            MyPhoneTheme(themeMode = themeMode, dynamicColor = false) {
                when (mode) {
                    "insights" -> CallInsightsScreen(
                        report = report,
                        onCallNumber = {},
                        onBack = {},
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
                }
            }
        }

        // CallInsightsScreen in Light then Dark
        listOf(ThemeMode.LIGHT, ThemeMode.DARK).forEach { tMode ->
            themeMode = tMode
            composeRule.waitForIdle()

            listOf("12", "12:34", "4").forEach { heroValue ->
                val style = composeRule.onNodeWithText(heroValue, useUnmergedTree = true)
                    .assertIsDisplayed()
                    .resolvedTextStyle()
                assertNumeralStyled(style.fontFeatureSettings)
                assertEquals(24.sp, style.fontSize)
                assertEquals(FontWeight.Bold, style.fontWeight)
            }
            composeRule.onNodeWithTag("insights_sim_section").assertIsDisplayed()
            assertNumeralStyled(composeRule.onNodeWithText("7 calls • 8:20", useUnmergedTree = true).resolvedTextStyle().fontFeatureSettings)
            composeRule.onNodeWithTag("insights_spam_section").assertIsDisplayed()
            assertNumeralStyled(composeRule.onNodeWithText("3×", useUnmergedTree = true).resolvedTextStyle().fontFeatureSettings)
            composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("insights_top_contacts_section"))
            composeRule.onNodeWithTag("insights_top_contacts_section").assertIsDisplayed()
            assertNumeralStyled(composeRule.onNodeWithText("5 calls • 6:40", useUnmergedTree = true).resolvedTextStyle().fontFeatureSettings)
        }

        // SettingsScreen
        mode = "settings"
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Call screening & blocking").assertIsDisplayed()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("About"))
        composeRule.onNode(hasScrollAction()).performScrollToNode(
            hasText("Version v${BuildConfig.VERSION_NAME}", substring = true),
        )
        val aboutStyle = composeRule.onNodeWithText(
            "Version v${BuildConfig.VERSION_NAME}",
            substring = true,
            useUnmergedTree = true,
        ).assertIsDisplayed().resolvedTextStyle()
        assertNumeralStyled(aboutStyle.fontFeatureSettings)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h640dp-xhdpi")
    fun `DialpadSheet fits compact 360x640 viewport with tabular keys, sublabels, smart paste chip, and Call button`() {
        val context = RuntimeEnvironment.getApplication()
        val clipboardManager = context.getSystemService(ClipboardManager::class.java)
        clipboardManager.setPrimaryClip(ClipData.newPlainText("dial", "+14155550101"))

        var input by mutableStateOf("")
        var called: String? = null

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
                    onCall = { called = it },
                    onCreateContact = {},
                    onDismiss = {},
                    onPopulateInput = { input = it },
                )
            }
        }

        // Empty input -> Smart Paste chip visible with tabular numerals
        val pasteChip = composeRule.onNodeWithTag("dialpad_smart_paste_chip", useUnmergedTree = true)
            .assertIsDisplayed()
        pasteChip.performClick()
        assertEquals("+14155550101", input)

        // Populated input -> formatted display, all 12 keys, direct chat, and Call button visible without clipping
        val inputStyle = composeRule.onNodeWithText("+1 (415) 555-0101", useUnmergedTree = true)
            .assertIsDisplayed()
            .resolvedTextStyle()
        assertNumeralStyled(inputStyle.fontFeatureSettings)

        listOf('1', '2', '3', '4', '5', '6', '7', '8', '9', '*', '0', '#').forEach { digit ->
            composeRule.onNodeWithTag("dialpad_key_$digit").assertIsDisplayed()
            val digitStyle = composeRule.onNode(
                hasText(digit.toString()) and hasAnyAncestor(hasTestTag("dialpad_key_$digit")),
                useUnmergedTree = true,
            ).resolvedTextStyle()
            assertNumeralStyled(digitStyle.fontFeatureSettings)
        }

        val abcStyle = composeRule.onNode(
            hasText("ABC") and hasAnyAncestor(hasTestTag("dialpad_key_2")),
            useUnmergedTree = true,
        ).assertIsDisplayed().resolvedTextStyle()
        assertEquals(DialKeySublabelStyle.letterSpacing, abcStyle.letterSpacing)

        composeRule.onNodeWithTag("dialpad_direct_chat_button").assertIsDisplayed()
        composeRule.onNodeWithText("Call").assertIsDisplayed().assertIsEnabled().performClick()
        assertEquals("+14155550101", called)
    }

    @Test
    fun `DialpadSheet renders cleanly on 411x914 viewport in Dark theme`() {
        var input by mutableStateOf("4155550101")
        var called: String? = null

        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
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

        val displayStyle = composeRule.onNodeWithText("(415) 555-0101", useUnmergedTree = true)
            .assertIsDisplayed()
            .resolvedTextStyle()
        assertNumeralStyled(displayStyle.fontFeatureSettings)

        val key5Style = composeRule.onNode(
            hasText("5") and hasAnyAncestor(hasTestTag("dialpad_key_5")),
            useUnmergedTree = true,
        ).resolvedTextStyle()
        assertNumeralStyled(key5Style.fontFeatureSettings)
        assertEquals(27.sp, key5Style.fontSize)

        composeRule.onNodeWithText("Call").assertIsDisplayed().assertIsEnabled().performClick()
        assertEquals("4155550101", called)
    }

    @Test
    fun `InCallScreen preserves pure white background, isForceDarkAllowed false, tabular timer, and swipe bar on 411x914`() {
        var callState by mutableStateOf(Call.STATE_RINGING)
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
                                id = "polish-incall-1",
                                number = "+14155550101",
                                displayName = "Alex Mercer",
                                state = callState,
                                connectTimeMillis = if (callState == Call.STATE_ACTIVE) {
                                    System.currentTimeMillis() - 42_000L
                                } else {
                                    0L
                                },
                                isHoldable = true,
                                isConference = false,
                                verificationStatus = 0,
                                simLabel = "SIM 1",
                            ),
                            elapsedSeconds = 42L,
                        ),
                        quickResponses = listOf("I'll call you back."),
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

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                assertFalse(hostView!!.isForceDarkAllowed)
            }
            val bgColors = ancestorBackgroundColors(composeRule.onNodeWithTag("incall_caller_title"))
            assertTrue("Expected Color.White root background, got $bgColors", Color.White in bgColors)

            // Incoming state -> swipe bar polish
            composeRule.onNodeWithTag("incoming_call_swipe_bar").assertIsDisplayed()
            composeRule.onNodeWithText("Decline").assertIsDisplayed()
            composeRule.onNodeWithText("Answer").assertIsDisplayed()
            composeRule.onNodeWithTag("incall_swipe_hint").assertIsDisplayed()

            // Active state -> tabular timer, SIM badge, caller title/subtitle, and IVR keypad
            callState = Call.STATE_ACTIVE
            composeRule.waitForIdle()

            val timerStyle = composeRule.onNodeWithTag("incall_status_label", useUnmergedTree = true)
                .assertIsDisplayed()
                .resolvedTextStyle()
            assertNumeralStyled(timerStyle.fontFeatureSettings)
            assertEquals(InCallStatusAccent, timerStyle.color)
            assertEquals(FontWeight.SemiBold, timerStyle.fontWeight)

            val simStyle = composeRule.onNodeWithText("SIM 1", useUnmergedTree = true)
                .assertIsDisplayed()
                .resolvedTextStyle()
            assertNumeralStyled(simStyle.fontFeatureSettings)

            val titleStyle = composeRule.onNodeWithTag("incall_caller_title", useUnmergedTree = true)
                .assertIsDisplayed()
                .resolvedTextStyle()
            assertNumeralStyled(titleStyle.fontFeatureSettings)
            assertEquals(InCallOnBackground, titleStyle.color)

            val subtitleStyle = composeRule.onNodeWithTag("incall_caller_subtitle", useUnmergedTree = true)
                .assertIsDisplayed()
                .resolvedTextStyle()
            assertNumeralStyled(subtitleStyle.fontFeatureSettings)
            assertEquals(InCallOnBackgroundSecondary, subtitleStyle.color)

            composeRule.onNodeWithTag("incall_action_keypad").performClick()
            composeRule.onNodeWithTag("incall_ivr_keypad").assertIsDisplayed()
            val dtmf5Style = composeRule.onNode(
                hasText("5") and hasAnyAncestor(hasTestTag("incall_ivr_key_5")),
                useUnmergedTree = true,
            ).resolvedTextStyle()
            assertNumeralStyled(dtmf5Style.fontFeatureSettings)
        } finally {
            isDebugInspectorInfoEnabled = prevInspector
        }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h640dp-xhdpi")
    fun `InCallScreen keeps tabular timer, swipe bar, and action controls visible on compact 360x640 viewport`() {
        var callState by mutableStateOf(Call.STATE_RINGING)

        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                InCallScreen(
                    state = InCallUiState(
                        primaryCall = ManagedCallUi(
                            id = "polish-compact-1",
                            number = "+14155550101",
                            displayName = "Alex Mercer",
                            state = callState,
                            connectTimeMillis = if (callState == Call.STATE_ACTIVE) {
                                System.currentTimeMillis() - 42_000L
                            } else {
                                0L
                            },
                            isHoldable = true,
                            isConference = false,
                            verificationStatus = 0,
                            simLabel = "SIM 1",
                        ),
                        elapsedSeconds = 42L,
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

        composeRule.onNodeWithTag("incoming_call_swipe_bar").assertIsDisplayed()
        callState = Call.STATE_ACTIVE
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("incall_status_label").assertIsDisplayed()
        composeRule.onNodeWithTag("incall_action_mute").assertIsDisplayed()
        composeRule.onNodeWithTag("incall_end_call_button").assertIsDisplayed()
    }

    private fun SemanticsNodeInteraction.resolvedTextStyle(): TextStyle {
        val results = mutableListOf<TextLayoutResult>()
        val action = fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult]
        assertTrue("Expected GetTextLayoutResult action on text node", action.action?.invoke(results) == true)
        assertTrue("Expected non-empty TextLayoutResult list", results.isNotEmpty())
        return results.first().layoutInput.style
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

    /** Numbers must say how their digits are set: tabular (ticking values) or proportional (phone numbers). */
    private fun assertNumeralStyled(featureSettings: String?) {
        assertTrue(
            "Expected explicit numeral styling, got $featureSettings",
            featureSettings == TabularFontFeature ||
                featureSettings == com.myphone.dialer.ui.theme.ProportionalNumeralsFontFeature,
        )
    }
}
