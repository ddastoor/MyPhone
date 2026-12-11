package com.myphone.dialer.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.net.Uri
import android.os.Looper
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.domain.telecom.BusinessCardOcrParser
import com.myphone.dialer.domain.telecom.GoogleLensHelper
import com.myphone.dialer.domain.telecom.PaymentLaunchHelper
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GoogleLensIntegrationFixTest {

    @get:Rule
    val composeRule = createComposeRule()

    private class TestLifecycleOwner : LifecycleOwner {
        val registry = LifecycleRegistry(this).apply {
            currentState = Lifecycle.State.STARTED
        }
        override val lifecycle: Lifecycle get() = registry
    }

    @Test
    fun `GoogleLensHelper builds ACTION_SEND image handoff prioritizing Lens then Google App and allocates FileProvider URIs`() {
        val baseContext = ApplicationProvider.getApplicationContext<Context>()
        val launched = mutableListOf<Intent>()
        val feedback = mutableListOf<String>()
        val recCtx = object : ContextWrapper(baseContext) {
            override fun startActivity(intent: Intent) {
                launched += intent
            }
        }

        val dummyImageFile = File(baseContext.cacheDir, "lens_scans/sample_card.jpg").apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(1, 2, 3, 4))
        }
        val providerUri = GoogleLensHelper.createCameraCaptureUri(baseContext)
        assertNotNull(providerUri)
        assertEquals("${baseContext.packageName}.fileprovider", providerUri!!.authority)

        val (preparedUri, mime) = GoogleLensHelper.prepareShareableImageUri(baseContext, Uri.fromFile(dummyImageFile))!!
        assertEquals("image/jpeg", mime)
        assertEquals("${baseContext.packageName}.fileprovider", preparedUri.authority)

        // No Lens -> the image goes to the phone's own scanner through the share sheet (non-Pixel phones)
        assertNull(GoogleLensHelper.buildLensImageShareIntent(baseContext, preparedUri))
        assertTrue(GoogleLensHelper.launchGoogleLensWithImage(recCtx, preparedUri) { feedback += it })
        assertEquals(GoogleLensHelper.LENS_MISSING_PICK_SCANNER_MESSAGE, feedback.single())
        assertEquals(Intent.ACTION_CHOOSER, launched.last().action)
        launched.clear()
        feedback.clear()

        // Google App image SEND handler registered -> prioritized after standalone Lens
        val quickSearchSend = Intent(Intent.ACTION_SEND).apply {
            type = "image/*"
            setPackage(GoogleLensHelper.GOOGLE_QUICK_SEARCH_BOX_PACKAGE)
        }
        registerResolvableActivity(baseContext, quickSearchSend, GoogleLensHelper.GOOGLE_QUICK_SEARCH_BOX_PACKAGE)
        launched.clear()
        assertTrue(GoogleLensHelper.launchGoogleLensWithImage(recCtx, preparedUri))
        assertEquals(GoogleLensHelper.GOOGLE_QUICK_SEARCH_BOX_PACKAGE, launched.single().`package`)
        assertEquals(Intent.ACTION_SEND, launched.single().action)
        assertTrue((launched.single().flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)

        // Dedicated com.google.ar.lens SEND handler takes top priority
        val lensSend = Intent(Intent.ACTION_SEND).apply {
            type = "image/*"
            setPackage(GoogleLensHelper.GOOGLE_LENS_PACKAGE)
        }
        registerResolvableActivity(baseContext, lensSend, GoogleLensHelper.GOOGLE_LENS_PACKAGE)
        launched.clear()
        assertTrue(GoogleLensHelper.launchGoogleLensWithImage(recCtx, preparedUri))
        assertEquals(GoogleLensHelper.GOOGLE_LENS_PACKAGE, launched.single().`package`)
        assertEquals(Intent.ACTION_SEND, launched.single().action)
    }

    @Test
    fun `BusinessCardOcrParser and PaymentLaunchHelper extract UPI QR links and VPAs alongside email and phone`() {
        val baseContext = ApplicationProvider.getApplicationContext<Context>()
        val launched = mutableListOf<Intent>()
        val recCtx = object : ContextWrapper(baseContext) {
            override fun startActivity(intent: Intent) {
                launched += intent
            }
        }

        // UPI Payment QR string scanned via Lens
        val qrParsed = BusinessCardOcrParser.parseSharedPayload(
            "upi://pay?pa=sharma.store@okicici&pn=Sharma%20General%20Store&tn=Invoice%2042&am=150",
        )
        assertNotNull(qrParsed)
        assertEquals("Sharma General Store", qrParsed!!.displayName)
        assertEquals("sharma.store@okicici", qrParsed.upiId)
        assertTrue(qrParsed.notes.contains("Invoice 42"))

        // Multi-line business card containing both standard email and dotless UPI VPA
        val cardParsed = BusinessCardOcrParser.parseSharedPayload(
            """
            Ravi Kumar
            +91 98200-11223
            Email: ravi@acme.in
            UPI: ravi@ybl
            """.trimIndent(),
        )
        assertNotNull(cardParsed)
        assertEquals("Ravi Kumar", cardParsed!!.displayName)
        assertEquals("+919820011223", cardParsed.primaryPhone)
        assertEquals("ravi@acme.in", cardParsed.email)
        assertEquals("ravi@ybl", cardParsed.upiId)

        // PaymentLaunchHelper.launchPayUpiAddress copies VPA and opens app normally without auto-pay
        val upiViewIntent = Intent(Intent.ACTION_VIEW, Uri.parse("upi://pay"))
        registerResolvableActivity(baseContext, upiViewIntent, PaymentLaunchHelper.PHONEPE_PACKAGE)
        val ok = PaymentLaunchHelper.launchPayUpiAddress(
            context = recCtx,
            upiAddress = "sharma.store@okicici",
            payeeName = "Sharma General Store",
        )
        assertTrue(ok)
        assertEquals(Intent.ACTION_MAIN, launched.single().action)
        assertEquals(PaymentLaunchHelper.PHONEPE_PACKAGE, launched.single().`package` ?: launched.single().component?.packageName)
        assertTrue("Must NOT auto-pay with upi://pay URI", launched.single().data == null)
        val clipboard = baseContext.getSystemService(ClipboardManager::class.java)
        assertEquals("sharma.store@okicici", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
    }

    @Test
    fun `MainPhoneScreen Lens Hub previews clipboard card, imports into SharedContactImportDialog, and persists UPI ID`() {
        val app = ApplicationProvider.getApplicationContext<MyPhoneApplication>()
        val clipboard = app.getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(
            ClipData.newPlainText(
                "Business card",
                "Kavita Mehta\n+91 98111-22334\nkavita@studio.in\nUPI: kavita@okicici",
            )
        )

        val vm = MainViewModel(app)
        try {
            composeRule.setContent {
                MyPhoneTheme(dynamicColor = false) {
                    MainPhoneScreen(
                        viewModel = vm,
                        onRequestDefaultDialer = {},
                        onRequestCallScreeningRole = {},
                    )
                }
            }

            composeRule.onNodeWithTag("search_bar_lens_button").assertIsDisplayed().performClick()
            composeRule.onNodeWithTag("google_lens_hub_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("lens_hub_detected_clip_card").assertIsDisplayed()
            composeRule.onNodeWithTag("lens_hub_use_clip_button").performScrollTo().performClick()

            composeRule.onNodeWithTag("google_lens_hub_dialog").assertDoesNotExist()
            composeRule.onNodeWithTag("shared_contact_import_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("shared_import_name_input").assertTextContains("Kavita Mehta")
            composeRule.onNodeWithTag("shared_import_phone_input").assertTextContains("+919811122334")
            composeRule.onNodeWithTag("shared_import_email_input").assertTextContains("kavita@studio.in")
            composeRule.onNodeWithTag("shared_import_upi_input").performScrollTo().assertTextContains("kavita@okicici")
            composeRule.onNodeWithTag("shared_import_pay_upi_button").performScrollTo().assertIsEnabled()

            assertNoEmojisInSemanticsTree()

            composeRule.onNodeWithTag("shared_import_save_button").performClick()
            composeRule.onNodeWithTag("shared_contact_import_dialog").assertDoesNotExist()

            val saved = app.container.contactsRepository.getLocalContactsSnapshot()
                .firstOrNull { it.displayName == "Kavita Mehta" }
            assertNotNull("Expected scanned contact to be saved", saved)
            assertEquals("kavita@okicici", vm.getUpiIdForContact(saved!!))
        } finally {
            clipboard.setPrimaryClip(ClipData.newPlainText("", ""))
            app.container.contactsRepository.getLocalContactsSnapshot(includeExpired = true)
                .filter { it.displayName == "Kavita Mehta" }
                .forEach { app.container.contactsRepository.deleteContact(it) }
            app.container.contactUpiRepository.deleteUpiId("+919811122334", "US")
        }
    }

    @Test
    fun `MainPhoneScreen Lens Hub extracts pasted OCR and auto-imports new clipboard text on return from live Lens`() {
        val app = ApplicationProvider.getApplicationContext<MyPhoneApplication>()
        val clipboard = app.getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newPlainText("Baseline", "old unrelated text"))

        val lensLaunch = Intent(Intent.ACTION_VIEW, Uri.parse(GoogleLensHelper.LENS_DEEP_LINK_URI)).apply {
            setPackage(GoogleLensHelper.GOOGLE_QUICK_SEARCH_BOX_PACKAGE)
        }
        registerResolvableActivity(app, lensLaunch, GoogleLensHelper.GOOGLE_QUICK_SEARCH_BOX_PACKAGE)

        val owner = TestLifecycleOwner().apply {
            registry.currentState = Lifecycle.State.RESUMED
        }
        val vm = MainViewModel(app)

        try {
            composeRule.setContent {
                CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                    MyPhoneTheme(dynamicColor = false) {
                        MainPhoneScreen(
                            viewModel = vm,
                            onRequestDefaultDialer = {},
                            onRequestCallScreeningRole = {},
                        )
                    }
                }
            }

            // 1. Inline OCR text extraction
            composeRule.onNodeWithTag("search_bar_lens_button").performClick()
            composeRule.onNodeWithTag("google_lens_hub_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("lens_hub_paste_input")
                .performScrollTo()
                .performTextInput("Arjun Verma\n+91 98765-43210\narjun@ybl")
            composeRule.onNodeWithTag("lens_hub_parse_button").performScrollTo().performClick()

            composeRule.onNodeWithTag("shared_contact_import_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("shared_import_name_input").assertTextContains("Arjun Verma")
            composeRule.onNodeWithTag("shared_import_phone_input").assertTextContains("+919876543210")
            composeRule.onNodeWithTag("shared_import_upi_input").performScrollTo().assertTextContains("arjun@ybl")
            composeRule.onNodeWithText("Cancel").performClick()
            composeRule.onNodeWithTag("shared_contact_import_dialog").assertDoesNotExist()

            // 2. Open Live Lens -> user copies text in Lens -> returns to MyPhone (ON_RESUME)
            composeRule.onNodeWithTag("search_bar_lens_button").performClick()
            composeRule.onNodeWithTag("lens_hub_open_live_button").performScrollTo().performClick()
            composeRule.onNodeWithTag("google_lens_hub_dialog").assertDoesNotExist()

            val startedLens = shadowOf(app).nextStartedActivity
            assertNotNull("Expected Google Lens launch intent", startedLens)
            assertEquals(GoogleLensHelper.GOOGLE_QUICK_SEARCH_BOX_PACKAGE, startedLens!!.`package`)

            // Simulate user pausing MyPhone, copying business card text in Lens, then resuming MyPhone
            clipboard.setPrimaryClip(
                ClipData.newPlainText("Copied in Lens", "Suresh Nair\n+91 99000-12345\nsuresh@okaxis")
            )
            composeRule.runOnUiThread {
                owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
                owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
            }
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("shared_contact_import_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("shared_import_name_input").assertTextContains("Suresh Nair")
            composeRule.onNodeWithTag("shared_import_phone_input").assertTextContains("+919900012345")
            composeRule.onNodeWithTag("shared_import_upi_input").performScrollTo().assertTextContains("suresh@okaxis")
            assertNoEmojisInSemanticsTree()
        } finally {
            clipboard.setPrimaryClip(ClipData.newPlainText("", ""))
        }
    }

    @Test
    fun `CreateEditContactDialog Scan with Google Lens fills Name, Phone, Email, and UPI fields via Lens Hub`() {
        val app = ApplicationProvider.getApplicationContext<MyPhoneApplication>()
        val vm = MainViewModel(app)

        try {
            composeRule.setContent {
                MyPhoneTheme(dynamicColor = false) {
                    MainPhoneScreen(
                        viewModel = vm,
                        onRequestDefaultDialer = {},
                        onRequestCallScreeningRole = {},
                    )
                }
            }

            // Switch to Contacts tab and open Create Contact dialog
            composeRule.onAllNodesWithText("Contacts").onLast().performClick()
            composeRule.onNodeWithText("Create new contact").assertIsDisplayed().performClick()
            composeRule.onNodeWithText("Create contact").assertIsDisplayed()

            composeRule.onNodeWithTag("contact_dialog_scan_lens_button").performScrollTo().performClick()
            composeRule.onNodeWithTag("google_lens_hub_dialog").assertIsDisplayed()

            composeRule.onNodeWithTag("lens_hub_paste_input")
                .performScrollTo()
                .performTextInput("Neha Joshi\n+91 98765-00112\nneha@design.co\nUPI: neha@oksbi")
            composeRule.onNodeWithTag("lens_hub_parse_button").performScrollTo().performClick()

            composeRule.onNodeWithTag("google_lens_hub_dialog").assertDoesNotExist()
            composeRule.onNodeWithText("Create contact").assertIsDisplayed()
            composeRule.onNodeWithText("Neha Joshi").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithText("+919876500112").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithText("neha@design.co").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("contact_dialog_upi_id_field").performScrollTo().assertTextContains("neha@oksbi")

            composeRule.onNodeWithText("Save").performClick()
            composeRule.waitForIdle()

            val saved = app.container.contactsRepository.getLocalContactsSnapshot()
                .firstOrNull { it.displayName == "Neha Joshi" }
            assertNotNull(saved)
            assertEquals("neha@oksbi", vm.getUpiIdForContact(saved!!))
            assertNoEmojisInSemanticsTree()
        } finally {
            app.container.contactsRepository.getLocalContactsSnapshot(includeExpired = true)
                .filter { it.displayName == "Neha Joshi" }
                .forEach { app.container.contactsRepository.deleteContact(it) }
            app.container.contactUpiRepository.deleteUpiId("+919876500112", "US")
        }
    }

    @Suppress("DEPRECATION")
    private fun registerResolvableActivity(
        context: Context,
        intentFilterSample: Intent,
        packageName: String,
    ) {
        val pm = shadowOf(context.packageManager)
        val resolveInfo = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                this.packageName = packageName
                this.name = "$packageName.LensTestActivity"
                this.enabled = true
                this.exported = true
            }
        }
        pm.addResolveInfoForIntent(intentFilterSample, resolveInfo)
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
