package com.myphone.dialer.ui

import android.Manifest
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.net.Uri
import android.provider.Settings
import android.view.accessibility.AccessibilityWindowInfo
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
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
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.domain.telecom.VideoCallIntegrationHelper
import com.myphone.dialer.domain.telecom.VideoCallProvider
import com.myphone.dialer.domain.telecom.VideoCallTarget
import com.myphone.dialer.domain.telecom.WhatsAppIntegrationHelper
import com.myphone.dialer.telecom.AutoCallBounds
import com.myphone.dialer.telecom.AutoCallDecision
import com.myphone.dialer.telecom.AutoCallNode
import com.myphone.dialer.telecom.AutoCallStage
import com.myphone.dialer.telecom.AutoCallWindow
import com.myphone.dialer.telecom.WhatsAppAutoCallEngine
import com.myphone.dialer.telecom.WhatsAppCallAccessibilityService
import com.myphone.dialer.ui.components.VideoCallChooserDialog
import com.myphone.dialer.ui.settings.SettingsScreen
import com.myphone.dialer.ui.theme.MyPhoneTheme
import org.junit.After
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
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
class WhatsAppAutoCallAccessibilityTest {

    @get:Rule
    val composeRule = createComposeRule()

    @After
    fun tearDown() {
        WhatsAppAutoCallEngine.disarm()
        val app = ApplicationProvider.getApplicationContext<Application>()
        Settings.Secure.putString(
            app.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            "",
        )
    }

    private fun locateManifestFile(): File {
        val candidates = listOf(
            File("src/main/AndroidManifest.xml"),
            File("app/src/main/AndroidManifest.xml"),
        )
        candidates.firstOrNull { it.exists() }?.let { return it }
        var dir: File? = File(System.getProperty("user.dir") ?: ".")
        while (dir != null) {
            listOf(
                File(dir, "src/main/AndroidManifest.xml"),
                File(dir, "app/src/main/AndroidManifest.xml"),
            ).firstOrNull { it.exists() }?.let { return it }
            dir = dir.parentFile
        }
        error("Unable to locate app/src/main/AndroidManifest.xml")
    }

    private fun enableAutoCallServiceSetting(context: Context, useShortComponentName: Boolean = false) {
        val component = WhatsAppCallAccessibilityService.componentName(context)
        val value = if (useShortComponentName) component.flattenToShortString() else component.flattenToString()
        Settings.Secure.putString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            "com.example.other/.Service:$value",
        )
    }

    private fun registerResolvable(context: Context, intent: Intent, pkg: String) {
        val info = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                packageName = pkg
                name = "$pkg.Activity"
                enabled = true
                exported = true
            }
        }
        shadowOf(context.packageManager).addResolveInfoForIntent(intent, info)
    }

    @Test
    fun `AndroidManifest registers WhatsAppCallAccessibilityService with BIND_ACCESSIBILITY_SERVICE and keeps zero INTERNET or QUERY_ALL_PACKAGES`() {
        val manifest = locateManifestFile().readText(Charsets.UTF_8)
        assertTrue(manifest.contains("android:name=\".telecom.WhatsAppCallAccessibilityService\""))
        assertTrue(manifest.contains("android:permission=\"android.permission.BIND_ACCESSIBILITY_SERVICE\""))
        assertTrue(manifest.contains("android:resource=\"@xml/whatsapp_call_accessibility_service\""))
        assertFalse(manifest.contains(Manifest.permission.INTERNET))
        assertFalse(manifest.contains(Manifest.permission.QUERY_ALL_PACKAGES))

        val app = ApplicationProvider.getApplicationContext<Application>()
        val serviceComponent = ComponentName(app, WhatsAppCallAccessibilityService::class.java)
        val serviceInfo = app.packageManager.getServiceInfo(serviceComponent, 0)
        assertEquals(Manifest.permission.BIND_ACCESSIBILITY_SERVICE, serviceInfo.permission)
        assertTrue(serviceInfo.exported)
    }

    @Test
    fun `isServiceEnabled checks ENABLED_ACCESSIBILITY_SERVICES for both full and short component strings`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        assertFalse(WhatsAppCallAccessibilityService.isServiceEnabled(app))

        enableAutoCallServiceSetting(app, useShortComponentName = false)
        assertTrue(WhatsAppCallAccessibilityService.isServiceEnabled(app))

        enableAutoCallServiceSetting(app, useShortComponentName = true)
        assertTrue(WhatsAppCallAccessibilityService.isServiceEnabled(app))
    }

    @Test
    fun `engine stays inert when unarmed or expired and disarms immediately on active Voip screen`() {
        val chatNodes = listOf(
            AutoCallNode(
                id = 1,
                parentId = null,
                viewIdResourceName = "com.whatsapp:id/menuitem_conversations_video_call",
                contentDescription = "Video call",
                bounds = AutoCallBounds(820, 90, 940, 210),
                isClickable = true,
            ),
        )
        val chatWindow = AutoCallWindow(
            windowId = 10,
            packageName = "com.whatsapp",
            layer = 0,
            bounds = AutoCallBounds(0, 0, 1080, 2400),
            isActive = true,
            nodes = chatNodes,
        )

        // 1. Unarmed -> None
        assertEquals(
            AutoCallDecision.None,
            WhatsAppAutoCallEngine.decideNextAction(null, listOf(chatWindow), "com.whatsapp.Conversation", 1080, 2400, 10_000L),
        )

        // 2. Expired -> Disarm
        WhatsAppAutoCallEngine.arm("com.whatsapp", isVideo = true, nowElapsedMs = 1_000L)
        val armed = WhatsAppAutoCallEngine.currentPending(nowElapsedMs = 1_500L)
        assertNotNull(armed)
        assertEquals(
            AutoCallDecision.Disarm,
            WhatsAppAutoCallEngine.decideNextAction(armed, listOf(chatWindow), "com.whatsapp.Conversation", 1080, 2400, 12_000L),
        )

        // 3. Active VoIP screen -> Disarm
        val voipWindow = AutoCallWindow(
            windowId = 11,
            packageName = "com.whatsapp",
            layer = 1,
            bounds = AutoCallBounds(0, 0, 1080, 2400),
            isActive = true,
            nodes = listOf(
                AutoCallNode(
                    id = 5,
                    parentId = null,
                    contentDescription = "End call",
                    bounds = AutoCallBounds(440, 1900, 640, 2100),
                    isClickable = true,
                ),
            ),
        )
        assertEquals(
            AutoCallDecision.Disarm,
            WhatsAppAutoCallEngine.decideNextAction(armed, listOf(voipWindow), "com.whatsapp.voipcalling.VoipActivityV2", 1080, 2400, 1_500L),
        )
    }

    @Test
    fun `engine waits during settle period and HomeActivity tabs before clicking`() {
        WhatsAppAutoCallEngine.arm("com.whatsapp", isVideo = true, nowElapsedMs = 1_000L)
        val pending = WhatsAppAutoCallEngine.currentPending(1_050L)!!

        val homeWindow = AutoCallWindow(
            windowId = 1,
            packageName = "com.whatsapp",
            bounds = AutoCallBounds(0, 0, 1080, 2400),
            isActive = true,
            nodes = listOf(
                AutoCallNode(id = 1, parentId = null, text = "Chats", bounds = AutoCallBounds(50, 2150, 250, 2300), isClickable = true),
                AutoCallNode(id = 2, parentId = null, text = "Updates", bounds = AutoCallBounds(300, 2150, 520, 2300), isClickable = true),
            ),
        )
        assertTrue(
            WhatsAppAutoCallEngine.decideNextAction(pending, listOf(homeWindow), "com.whatsapp.HomeActivity", 1080, 2400, 1_050L) is AutoCallDecision.Wait,
        )
        assertTrue(
            WhatsAppAutoCallEngine.decideNextAction(pending, listOf(homeWindow), "com.whatsapp.HomeActivity", 1080, 2400, 1_500L) is AutoCallDecision.Wait,
        )

        // During settle window (< 220 ms) on Conversation, wait so stale background chat settles
        val convWindow = AutoCallWindow(
            windowId = 2,
            packageName = "com.whatsapp",
            bounds = AutoCallBounds(0, 0, 1080, 2400),
            isActive = true,
            nodes = listOf(
                AutoCallNode(id = 10, parentId = null, viewIdResourceName = "com.whatsapp:id/entry", text = "Type a message", bounds = AutoCallBounds(100, 2100, 800, 2250)),
                AutoCallNode(id = 11, parentId = null, contentDescription = "Video call", bounds = AutoCallBounds(820, 90, 940, 210), isClickable = true),
            ),
        )
        val settleDecision = WhatsAppAutoCallEngine.decideNextAction(pending, listOf(convWindow), "com.whatsapp.Conversation", 1080, 2400, 1_100L)
        assertTrue(settleDecision is AutoCallDecision.Wait)
    }

    @Test
    fun `engine clicks top-bar Video call button, ignores chat message bubbles, and clicks confirmation dialog`() {
        WhatsAppAutoCallEngine.arm("com.whatsapp", isVideo = true, nowElapsedMs = 1_000L)
        val pending0 = WhatsAppAutoCallEngine.currentPending(1_400L)!!

        val chatWindow = AutoCallWindow(
            windowId = 10,
            packageName = "com.whatsapp",
            bounds = AutoCallBounds(0, 0, 1080, 2400),
            isActive = true,
            nodes = listOf(
                AutoCallNode(id = 1, parentId = null, viewIdResourceName = "com.whatsapp:id/messages_list", bounds = AutoCallBounds(0, 260, 1080, 2100), isScrollable = true),
                // Decoy message bubble inside chat history saying "Video call"
                AutoCallNode(id = 2, parentId = 1, text = "Video call", bounds = AutoCallBounds(120, 1100, 500, 1200), isClickable = true),
                // Real top-bar button with obfuscated viewId
                AutoCallNode(id = 3, parentId = null, viewIdResourceName = "com.whatsapp:id/0_resource_name_obfuscated", contentDescription = "Video call", bounds = AutoCallBounds(820, 90, 940, 210), isClickable = true),
            ),
        )

        val step1 = WhatsAppAutoCallEngine.decideNextAction(pending0, listOf(chatWindow), "com.whatsapp.Conversation", 1080, 2400, 1_400L)
        assertEquals(AutoCallDecision.ClickNode(10, 3, AutoCallStage.AWAITING_CONFIRM_OR_SHEET, disarmAfterClick = false), step1)

        // Record click -> Confirmation dialog pops with [Cancel] [Call]
        WhatsAppAutoCallEngine.recordClickAdvance(AutoCallStage.AWAITING_CONFIRM_OR_SHEET, disarmNow = false, nowElapsedMs = 1_400L)
        val pending1 = WhatsAppAutoCallEngine.currentPending(1_900L)!!
        val confirmWindow = AutoCallWindow(
            windowId = 11,
            packageName = "com.whatsapp",
            windowType = AccessibilityWindowInfo.TYPE_APPLICATION,
            layer = 2,
            bounds = AutoCallBounds(100, 900, 980, 1400),
            isActive = true,
            nodes = listOf(
                AutoCallNode(id = 20, parentId = null, text = "Start video call?", bounds = AutoCallBounds(140, 960, 900, 1040)),
                AutoCallNode(id = 21, parentId = null, viewIdResourceName = "android:id/button2", text = "Cancel", bounds = AutoCallBounds(500, 1240, 680, 1340), isClickable = true),
                AutoCallNode(id = 22, parentId = null, viewIdResourceName = "android:id/button1", text = "Call", bounds = AutoCallBounds(700, 1240, 880, 1340), isClickable = true),
            ),
        )

        val step2 = WhatsAppAutoCallEngine.decideNextAction(pending1, listOf(chatWindow, confirmWindow), null, 1080, 2400, 1_900L)
        assertEquals(AutoCallDecision.ClickNode(11, 22, AutoCallStage.AWAITING_CONFIRM_ONLY, disarmAfterClick = true), step2)
    }

    @Test
    fun `engine handles 2025-2026 unified Call top-bar dropdown menu into Video call item even with obfuscated IDs`() {
        WhatsAppAutoCallEngine.arm("com.whatsapp", isVideo = true, nowElapsedMs = 1_000L)
        val pending0 = WhatsAppAutoCallEngine.currentPending(1_400L)!!

        // Conversation toolbar with unified "Call" icon (plus contact name on the left that must not be clicked)
        val chatWindow = AutoCallWindow(
            windowId = 20,
            packageName = "com.whatsapp",
            layer = 0,
            bounds = AutoCallBounds(0, 0, 1080, 2400),
            isActive = true,
            nodes = listOf(
                AutoCallNode(id = 1, parentId = null, contentDescription = "Back", bounds = AutoCallBounds(10, 90, 110, 200), isClickable = true),
                AutoCallNode(id = 2, parentId = null, text = "Call Center", bounds = AutoCallBounds(150, 90, 420, 180), isClickable = true),
                AutoCallNode(id = 3, parentId = null, viewIdResourceName = "com.whatsapp:id/0_resource_name_obfuscated", contentDescription = "Call", bounds = AutoCallBounds(820, 90, 940, 210), isClickable = true),
            ),
        )

        val clickUnifiedCall = WhatsAppAutoCallEngine.decideNextAction(pending0, listOf(chatWindow), "com.whatsapp.Conversation", 1080, 2400, 1_400L)
        assertEquals(AutoCallDecision.ClickNode(20, 3, AutoCallStage.CLICK_MENU_OR_CONFIRM, disarmAfterClick = false), clickUnifiedCall)

        // Advance stage -> WhatsApp opens PopupWindow dropdown with non-clickable TextView inside clickable LinearLayout row
        WhatsAppAutoCallEngine.recordClickAdvance(AutoCallStage.CLICK_MENU_OR_CONFIRM, disarmNow = false, nowElapsedMs = 1_400L)
        val pending1 = WhatsAppAutoCallEngine.currentPending(1_900L)!!
        val popupMenuWindow = AutoCallWindow(
            windowId = 21,
            packageName = "com.whatsapp",
            windowType = AccessibilityWindowInfo.TYPE_APPLICATION,
            layer = 2,
            bounds = AutoCallBounds(480, 220, 1020, 560),
            isActive = true,
            nodes = listOf(
                AutoCallNode(id = 30, parentId = null, bounds = AutoCallBounds(490, 230, 1010, 370), isClickable = true),
                AutoCallNode(id = 31, parentId = 30, text = "Voice call", bounds = AutoCallBounds(560, 270, 960, 330), isClickable = false),
                AutoCallNode(id = 32, parentId = null, bounds = AutoCallBounds(490, 380, 1010, 520), isClickable = true),
                AutoCallNode(id = 33, parentId = 32, text = "Video call", bounds = AutoCallBounds(560, 420, 960, 480), isClickable = false),
            ),
        )

        val clickVideoMenuOption = WhatsAppAutoCallEngine.decideNextAction(
            pending = pending1,
            windows = listOf(chatWindow, popupMenuWindow),
            activeWindowClassName = "android.widget.PopupWindow",
            screenWidthPx = 1080,
            screenHeightPx = 2400,
            nowElapsedMs = 1_900L,
        )
        assertEquals(
            AutoCallDecision.ClickNode(21, 32, AutoCallStage.AWAITING_CONFIRM_ONLY, disarmAfterClick = false),
            clickVideoMenuOption,
        )
    }

    @Test
    fun `when accessibility helper is enabled launchVideoCallTarget and launchWhatsAppCall arm engine and open direct chat`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        enableAutoCallServiceSetting(app)

        val waChatIntent = Intent(Intent.ACTION_VIEW, Uri.parse("whatsapp://send?phone=918928389079"))
            .setPackage(VideoCallIntegrationHelper.WHATSAPP_PACKAGE)
        registerResolvable(app, waChatIntent, VideoCallIntegrationHelper.WHATSAPP_PACKAGE)

        val launched = mutableListOf<Intent>()
        val recCtx = object : ContextWrapper(app) {
            override fun startActivity(intent: Intent) {
                launched += intent
            }
        }

        val target = VideoCallTarget(
            provider = VideoCallProvider.WHATSAPP_VIDEO,
            packageName = VideoCallIntegrationHelper.WHATSAPP_PACKAGE,
            displayName = VideoCallProvider.WHATSAPP_VIDEO.label,
            launchIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(
                    Uri.parse("content://com.android.contacts/data/999"),
                    VideoCallIntegrationHelper.MIME_WHATSAPP_VIDEO_CALL,
                )
                setPackage(VideoCallIntegrationHelper.WHATSAPP_PACKAGE)
            },
            e164Number = "+918928389079",
            rawNumber = "+918928389079",
            contactName = "Maher Dhamodiwala",
            defaultCountryIso = "IN",
        )

        assertTrue(VideoCallIntegrationHelper.launchVideoCallTarget(recCtx, target))
        assertEquals(1, launched.size)
        assertEquals("whatsapp://send?phone=918928389079", launched.single().data.toString())
        assertEquals(VideoCallIntegrationHelper.WHATSAPP_PACKAGE, launched.single().`package`)

        val armedVideo = WhatsAppAutoCallEngine.currentPending()
        assertNotNull(armedVideo)
        assertTrue(armedVideo!!.isVideo)
        assertEquals(VideoCallIntegrationHelper.WHATSAPP_PACKAGE, armedVideo.packageName)

        // Voice call via WhatsAppIntegrationHelper also arms with isVideo = false
        launched.clear()
        assertTrue(
            WhatsAppIntegrationHelper.launchWhatsAppCall(
                context = recCtx,
                rawNumber = "+918928389079",
                preferVideo = false,
                defaultCountryIso = "IN",
                contactName = "Maher Dhamodiwala",
            ),
        )
        assertEquals("whatsapp://send?phone=918928389079", launched.single().data.toString())
        val armedVoice = WhatsAppAutoCallEngine.currentPending()
        assertNotNull(armedVoice)
        assertFalse(armedVoice!!.isVideo)
    }

    @Test
    fun `VideoCallChooserDialog shows onboarding when disabled and hides banner when enabled with zero emojis`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val target = VideoCallTarget(
            provider = VideoCallProvider.WHATSAPP_VIDEO,
            packageName = VideoCallIntegrationHelper.WHATSAPP_PACKAGE,
            displayName = VideoCallProvider.WHATSAPP_VIDEO.label,
            launchIntent = Intent(Intent.ACTION_VIEW, Uri.parse("whatsapp://send?phone=918928389079"))
                .setPackage(VideoCallIntegrationHelper.WHATSAPP_PACKAGE),
            e164Number = "+918928389079",
            rawNumber = "+918928389079",
            defaultCountryIso = "IN",
            requiresInAppCallTap = true,
        )

        var triggerRecompose by mutableStateOf(0)
        composeRule.setContent {
            triggerRecompose
            MyPhoneTheme(dynamicColor = false) {
                key(triggerRecompose) {
                    VideoCallChooserDialog(
                        rawNumber = "+918928389079",
                        targets = listOf(target),
                        defaultCountryIso = "IN",
                        onDismiss = {},
                        onSelectTarget = {},
                    )
                }
            }
        }

        // 1. Disabled state: banner and Enable Auto-Call button visible
        composeRule.onNodeWithTag("whatsapp_auto_call_banner").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("whatsapp_enable_auto_call_button").assertIsDisplayed()
        composeRule.onNodeWithTag("whatsapp_app_info_button").assertIsDisplayed()
        composeRule.onNodeWithText("Open WhatsApp Video chat to start video call").assertIsDisplayed()
        assertNoEmojisInSemanticsTree()

        // 2. Enabled state: banner disappears and subtitle reflects Auto-start
        enableAutoCallServiceSetting(app)
        triggerRecompose++
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("whatsapp_auto_call_banner").assertDoesNotExist()
        composeRule.onNodeWithText("Auto-start video call via WhatsApp Video").assertIsDisplayed()
        assertNoEmojisInSemanticsTree()
    }

    @Test
    fun `SettingsScreen renders WhatsApp auto-call helper row below Insights & Vault backup with zero emojis`() {
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                SettingsScreen(
                    settings = com.myphone.dialer.data.AppSettings(),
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
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("settings_whatsapp_auto_call_row"))
        composeRule.onNodeWithTag("settings_whatsapp_auto_call_row").assertIsDisplayed()
        assertNoEmojisInSemanticsTree()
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
