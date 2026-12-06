package com.myphone.dialer.domain

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.Build
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.content.IntentCompat
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.telecom.PaymentLaunchHelper
import com.myphone.dialer.telecom.CallManager
import com.myphone.dialer.telecom.CompletedCallFollowUp
import com.myphone.dialer.ui.MainPhoneScreen
import com.myphone.dialer.ui.MainViewModel
import com.myphone.dialer.ui.theme.MyPhoneTheme
import kotlinx.coroutines.flow.MutableStateFlow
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
import org.robolectric.shadows.ShadowToast
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
class UpiGooglePayLaunchFixTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun locateMainManifest(): File {
        val candidates = listOf(
            File("src/main/AndroidManifest.xml"),
            File("app/src/main/AndroidManifest.xml"),
        )
        return candidates.firstOrNull { it.isFile }
            ?: generateSequence(File(System.getProperty("user.dir") ?: ".")) { it.parentFile }
                .mapNotNull { dir ->
                    listOf(
                        File(dir, "src/main/AndroidManifest.xml"),
                        File(dir, "app/src/main/AndroidManifest.xml"),
                    ).firstOrNull { it.isFile }
                }
                .firstOrNull()
            ?: error("Unable to locate app/src/main/AndroidManifest.xml from user.dir=${System.getProperty("user.dir")}")
    }

    private fun recordingContext(
        base: Context,
        launched: MutableList<Intent>,
        failPredicate: (Intent) -> Boolean = { false },
    ): Context = object : ContextWrapper(base) {
        override fun startActivity(intent: Intent) {
            launched += intent
            if (failPredicate(intent)) {
                throw ActivityNotFoundException("Blocked in test: ${intent.action} ${intent.`package`}")
            }
        }
    }

    private fun registerInstalledLauncherApp(
        context: Context,
        packageName: String,
        activityName: String = "$packageName.MainActivity",
        appLabel: String? = null,
    ) {
        val shadowPm = shadowOf(context.packageManager)
        val component = ComponentName(packageName, activityName)
        val addedActivity = shadowPm.addActivityIfNotPresent(component)
        addedActivity.enabled = true
        addedActivity.exported = true
        val appInfo = (addedActivity.applicationInfo ?: ApplicationInfo()).apply {
            this.packageName = packageName
            enabled = true
            if (appLabel != null) {
                nonLocalizedLabel = appLabel
            }
        }
        addedActivity.applicationInfo = appInfo
        if (appLabel != null) {
            addedActivity.nonLocalizedLabel = appLabel
        }
        shadowPm.getInternalMutablePackageInfo(packageName).apply {
            this.packageName = packageName
            this.applicationInfo = appInfo
        }
        shadowPm.addIntentFilterForActivity(
            component,
            IntentFilter(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            },
        )
    }

    private fun registerUpiOnlyApp(
        context: Context,
        packageName: String,
        activityName: String = "$packageName.UpiActivity",
        label: String? = null,
    ) {
        val resolveInfo = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                this.packageName = packageName
                this.name = activityName
                if (label != null) {
                    this.nonLocalizedLabel = label
                }
            }
            if (label != null) {
                this.nonLocalizedLabel = label
            }
        }
        shadowOf(context.packageManager).addResolveInfoForIntent(
            PaymentLaunchHelper.buildUpiIntent(),
            resolveInfo,
        )
    }

    private fun Element.androidAttr(localName: String): String {
        val ns = getAttributeNS("http://schemas.android.com/apk/res/android", localName)
        return ns.ifBlank { getAttribute("android:$localName") }
    }

    private fun targetPackageOf(intent: Intent): String? =
        intent.`package`?.takeIf { it.isNotBlank() } ?: intent.component?.packageName

    @Test
    fun `AndroidManifest queries declare Google Pay and major UPI packages and upi scheme without INTERNET or QUERY_ALL_PACKAGES`() {
        val manifestFile = locateMainManifest()
        val doc = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
        }.newDocumentBuilder().parse(manifestFile)

        val permissionNodes = doc.getElementsByTagName("uses-permission")
        val xmlPermissions = (0 until permissionNodes.length).mapNotNull { idx ->
            (permissionNodes.item(idx) as? Element)?.androidAttr("name")?.takeIf { it.isNotBlank() }
        }.toSet()

        assertFalse("Manifest must NEVER declare INTERNET", Manifest.permission.INTERNET in xmlPermissions)
        assertFalse(
            "Manifest must NEVER declare QUERY_ALL_PACKAGES",
            "android.permission.QUERY_ALL_PACKAGES" in xmlPermissions,
        )

        val context = ApplicationProvider.getApplicationContext<Context>()
        val pmPkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()),
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        }
        val runtimePermissions = pmPkgInfo.requestedPermissions?.toSet().orEmpty()
        assertFalse("PackageInfo must NEVER contain INTERNET", Manifest.permission.INTERNET in runtimePermissions)
        assertFalse(
            "PackageInfo must NEVER contain QUERY_ALL_PACKAGES",
            "android.permission.QUERY_ALL_PACKAGES" in runtimePermissions,
        )

        val queriesNodes = doc.getElementsByTagName("queries")
        assertTrue("Manifest must declare <queries>", queriesNodes.length > 0)

        val queriedPackages = mutableSetOf<String>()
        val queriedViewSchemes = mutableSetOf<String>()

        for (qIdx in 0 until queriesNodes.length) {
            val queriesEl = queriesNodes.item(qIdx) as? Element ?: continue

            val pkgNodes = queriesEl.getElementsByTagName("package")
            for (pIdx in 0 until pkgNodes.length) {
                val pkgName = (pkgNodes.item(pIdx) as? Element)?.androidAttr("name").orEmpty()
                if (pkgName.isNotBlank()) {
                    queriedPackages += pkgName
                }
            }

            val intentNodes = queriesEl.getElementsByTagName("intent")
            for (iIdx in 0 until intentNodes.length) {
                val intentEl = intentNodes.item(iIdx) as? Element ?: continue
                val actions = intentEl.getElementsByTagName("action")
                val actionNames = (0 until actions.length).mapNotNull { aIdx ->
                    (actions.item(aIdx) as? Element)?.androidAttr("name")
                }
                if (Intent.ACTION_VIEW in actionNames) {
                    val dataNodes = intentEl.getElementsByTagName("data")
                    for (dIdx in 0 until dataNodes.length) {
                        val scheme = (dataNodes.item(dIdx) as? Element)?.androidAttr("scheme").orEmpty()
                        if (scheme.isNotBlank()) {
                            queriedViewSchemes += scheme
                        }
                    }
                }
            }
        }

        listOf(
            "com.google.android.apps.nbu.paisa.user",
            "com.google.android.apps.walletnfcrel",
            "com.phonepe.app",
            "net.one97.paytm",
            "in.org.npci.upiapp",
        ).forEach { expectedPkg ->
            assertTrue(
                "Manifest <queries> must explicitly declare <package android:name=\"$expectedPkg\" />",
                expectedPkg in queriedPackages,
            )
        }

        assertTrue(
            "Manifest <queries> must declare ACTION_VIEW with <data android:scheme=\"upi\" />",
            "upi" in queriedViewSchemes,
        )
        listOf("tez", "gpay", "phonepe", "paytmmp").forEach { scheme ->
            assertTrue(
                "Manifest <queries> must declare ACTION_VIEW with <data android:scheme=\"$scheme\" />",
                scheme in queriedViewSchemes,
            )
        }
    }

    @Test
    fun `Google Pay India installed with MAIN LAUNCHER activity without upi scheme copies full E164 number and launches Google Pay cleanly`() {
        val baseContext = ApplicationProvider.getApplicationContext<Context>()
        val clipboard = baseContext.getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newPlainText("clear", ""))

        registerInstalledLauncherApp(
            context = baseContext,
            packageName = PaymentLaunchHelper.GOOGLE_PAY_INDIA_PACKAGE,
            appLabel = "Google Pay",
        )
        assertTrue(
            "Bare upi://pay query is intentionally unregistered in this test",
            baseContext.packageManager.queryIntentActivities(PaymentLaunchHelper.buildUpiIntent(), 0).isEmpty(),
        )

        val launched = mutableListOf<Intent>()
        val feedback = mutableListOf<String>()
        val recCtx = recordingContext(baseContext, launched)

        val ok = PaymentLaunchHelper.launchPayNumber(recCtx, "+91 98765-43210", "IN") { feedback += it }

        assertTrue("Expected Google Pay India launch to succeed", ok)
        assertEquals("+919876543210", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
        assertEquals(1, launched.size)
        val intent = launched.single()
        assertEquals(PaymentLaunchHelper.GOOGLE_PAY_INDIA_PACKAGE, targetPackageOf(intent))
        assertEquals(Intent.ACTION_MAIN, intent.action)
        assertTrue(intent.categories?.contains(Intent.CATEGORY_LAUNCHER) == true)
        assertNull("Normal app launch must NOT carry a upi://pay data URI", intent.data)
        assertTrue((intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
        assertEquals("Copied +919876543210 \u2022 Opening Google Pay", feedback.single())
        assertFalse(feedback.single().contains("no UPI app installed", ignoreCase = true))
    }

    @Test
    fun `Google Pay India installed alongside upi pay filter still launches normally via ACTION_MAIN without auto-pay URI`() {
        val baseContext = ApplicationProvider.getApplicationContext<Context>()
        val clipboard = baseContext.getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newPlainText("clear", ""))

        registerInstalledLauncherApp(
            context = baseContext,
            packageName = PaymentLaunchHelper.GOOGLE_PAY_INDIA_PACKAGE,
            appLabel = "Google Pay",
        )
        registerUpiOnlyApp(
            context = baseContext,
            packageName = PaymentLaunchHelper.GOOGLE_PAY_INDIA_PACKAGE,
            activityName = "${PaymentLaunchHelper.GOOGLE_PAY_INDIA_PACKAGE}.UpiBridgeActivity",
            label = "Google Pay",
        )

        val launched = mutableListOf<Intent>()
        val feedback = mutableListOf<String>()
        val recCtx = recordingContext(baseContext, launched)

        val ok = PaymentLaunchHelper.launchPayNumber(recCtx, "09876543210", "IN") { feedback += it }

        assertTrue(ok)
        assertEquals("+919876543210", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
        assertEquals(1, launched.size)
        val intent = launched.single()
        assertEquals(Intent.ACTION_MAIN, intent.action)
        assertTrue(intent.categories?.contains(Intent.CATEGORY_LAUNCHER) == true)
        assertEquals(PaymentLaunchHelper.GOOGLE_PAY_INDIA_PACKAGE, targetPackageOf(intent))
        assertTrue((intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
        assertNull("Must NOT auto-pay with upi://pay URI", intent.data)
        assertTrue(feedback.single().contains("Opening Google Pay"))
        assertFalse(feedback.single().contains("no UPI app installed", ignoreCase = true))
    }

    @Test
    fun `Google Pay Wallet Global installed without upi pay launches Google Pay cleanly and copies full country-code number`() {
        val baseContext = ApplicationProvider.getApplicationContext<Context>()
        val clipboard = baseContext.getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newPlainText("clear", ""))

        registerInstalledLauncherApp(
            context = baseContext,
            packageName = PaymentLaunchHelper.GOOGLE_PAY_GLOBAL_PACKAGE,
            appLabel = "Google Wallet",
        )

        val launched = mutableListOf<Intent>()
        val feedback = mutableListOf<String>()
        val recCtx = recordingContext(baseContext, launched)

        val ok = PaymentLaunchHelper.launchPayNumber(recCtx, "+1 (415) 555-0199", "US") { feedback += it }

        assertTrue(ok)
        assertEquals("+14155550199", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
        assertEquals(1, launched.size)
        val intent = launched.single()
        assertEquals(PaymentLaunchHelper.GOOGLE_PAY_GLOBAL_PACKAGE, targetPackageOf(intent))
        assertEquals(Intent.ACTION_MAIN, intent.action)
        assertNull(intent.data)
        assertTrue((intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
        assertEquals("Copied +14155550199 \u2022 Opening Google Pay", feedback.single())
        assertFalse(feedback.single().contains("no UPI app installed", ignoreCase = true))
    }

    @Test
    fun `Multiple installed UPI apps launch ACTION_CHOOSER containing normal launcher intents and copy full number`() {
        val baseContext = ApplicationProvider.getApplicationContext<Context>()
        val clipboard = baseContext.getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newPlainText("clear", ""))

        registerInstalledLauncherApp(
            context = baseContext,
            packageName = PaymentLaunchHelper.GOOGLE_PAY_INDIA_PACKAGE,
            appLabel = "Google Pay",
        )
        registerInstalledLauncherApp(
            context = baseContext,
            packageName = PaymentLaunchHelper.PHONEPE_PACKAGE,
            appLabel = "PhonePe",
        )

        val launched = mutableListOf<Intent>()
        val feedback = mutableListOf<String>()
        val recCtx = recordingContext(baseContext, launched)

        val ok = PaymentLaunchHelper.launchPayNumber(recCtx, "+91 98765-43210", "IN") { feedback += it }

        assertTrue(ok)
        assertEquals("+919876543210", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
        assertEquals(1, launched.size)

        val chooser = launched.single()
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        assertTrue((chooser.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)

        val primaryIntent = IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java)
        assertNotNull("Chooser must contain primary EXTRA_INTENT", primaryIntent)
        val initialIntents = IntentCompat.getParcelableArrayExtra(
            chooser,
            Intent.EXTRA_INITIAL_INTENTS,
            Intent::class.java,
        )?.filterIsInstance<Intent>().orEmpty()

        val allIntents = listOfNotNull(primaryIntent) + initialIntents
        val allTargetPackages = allIntents.mapNotNull(::targetPackageOf).toSet()

        assertTrue(
            "Chooser targets must include Google Pay, got $allTargetPackages",
            PaymentLaunchHelper.GOOGLE_PAY_INDIA_PACKAGE in allTargetPackages,
        )
        assertTrue(
            "Chooser targets must include PhonePe, got $allTargetPackages",
            PaymentLaunchHelper.PHONEPE_PACKAGE in allTargetPackages,
        )
        allIntents.forEach { targetIntent ->
            assertEquals(Intent.ACTION_MAIN, targetIntent.action)
            assertNull("Normal launch intent must not contain auto-pay URI", targetIntent.data)
        }
        assertEquals("Copied +919876543210 \u2014 choose a payment app", feedback.single())
        assertFalse(feedback.single().contains("no UPI app installed", ignoreCase = true))
    }

    @Test
    fun `Generic third-party bank UPI app registered via ACTION_VIEW upi pay is discovered and launched normally via ACTION_MAIN`() {
        val baseContext = ApplicationProvider.getApplicationContext<Context>()
        val clipboard = baseContext.getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newPlainText("clear", ""))

        registerUpiOnlyApp(
            context = baseContext,
            packageName = "com.example.bankupi",
            label = "Bank UPI",
        )

        val launched = mutableListOf<Intent>()
        val feedback = mutableListOf<String>()
        val recCtx = recordingContext(baseContext, launched)

        val ok = PaymentLaunchHelper.launchPayNumber(recCtx, "+91 98765-43210", "IN") { feedback += it }

        assertTrue(ok)
        assertEquals("+919876543210", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
        assertEquals(1, launched.size)
        val intent = launched.single()
        assertEquals(Intent.ACTION_MAIN, intent.action)
        assertEquals("com.example.bankupi", targetPackageOf(intent))
        assertNull("Must NOT auto-pay via upi://pay", intent.data)
        assertTrue(feedback.single().contains("+919876543210"))
        assertFalse(feedback.single().contains("no UPI app installed", ignoreCase = true))
    }

    @Test
    fun `Genuine zero UPI apps installed copies full number and emits clipboard-only fallback without crashing`() {
        val baseContext = ApplicationProvider.getApplicationContext<Context>()
        val clipboard = baseContext.getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newPlainText("clear", ""))

        val launched = mutableListOf<Intent>()
        val feedback = mutableListOf<String>()
        val recCtx = recordingContext(baseContext, launched)

        val ok = PaymentLaunchHelper.launchPayNumber(recCtx, "+91 98765-43210", "IN") { feedback += it }

        assertFalse(ok)
        assertTrue(launched.isEmpty())
        assertEquals("+919876543210", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
        assertEquals("Copied +919876543210 to clipboard (no UPI app installed)", feedback.single())

        feedback.clear()
        val blankOk = PaymentLaunchHelper.launchPayNumber(recCtx, "   ", "IN") { feedback += it }
        assertFalse(blankOk)
        assertTrue(launched.isEmpty())
        assertEquals("No valid phone number to copy for payment", feedback.single())
    }

    @Test
    fun `MainPhoneScreen post_call_followup_card Pay button copies full number, shows Material 3 UPI picker even for 1 app, and launches Google Pay normally`() {
        val app = ApplicationProvider.getApplicationContext<MyPhoneApplication>()
        val clipboard = app.getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newPlainText("clear", ""))

        registerInstalledLauncherApp(
            context = app,
            packageName = PaymentLaunchHelper.GOOGLE_PAY_INDIA_PACKAGE,
            appLabel = "Google Pay",
        )

        val lastCallField = CallManager::class.java.getDeclaredField("_lastCompletedCall").apply {
            isAccessible = true
        }
        @Suppress("UNCHECKED_CAST")
        val mutableLastCompleted = lastCallField.get(CallManager) as MutableStateFlow<CompletedCallFollowUp?>

        var hostContext: Context? = null
        try {
            CallManager.clearLastCompletedCall()
            val vm = MainViewModel(app)
            composeRule.setContent {
                hostContext = LocalContext.current
                MyPhoneTheme(dynamicColor = false) {
                    MainPhoneScreen(
                        viewModel = vm,
                        onRequestDefaultDialer = {},
                        onRequestCallScreeningRole = {},
                    )
                }
            }

            mutableLastCompleted.value = CompletedCallFollowUp(
                number = "+91 98765-43210",
                displayName = "Priya Sharma",
                direction = CallDirectionType.INCOMING,
                durationSeconds = 90L,
                endedAtMillis = System.currentTimeMillis(),
                latestNote = "Send UPI payment",
                contactEmail = "priya@acme.com",
            )
            composeRule.waitForIdle()

            while (shadowOf(app).nextStartedActivity != null) {
                // drain any unrelated startup intents
            }
            (hostContext as? Activity)?.let { act ->
                while (shadowOf(act).nextStartedActivity != null) {
                    // drain any unrelated host activity intents
                }
            }
            ShadowToast.reset()

            composeRule.onNodeWithTag("post_call_followup_card").assertIsDisplayed()
            composeRule.onNodeWithTag("post_call_followup_open_actions").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("action_pay_number").performScrollTo().assertIsDisplayed().performClick()
            composeRule.waitForIdle()

            // Immediately copies full E.164 number and opens the in-app picker without jumping out
            assertEquals("+919876543210", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
            val prematureIntent = (hostContext as? Activity)?.let { shadowOf(it).nextStartedActivity }
                ?: shadowOf(app).nextStartedActivity
            assertNull("Must NOT auto-launch UPI app before user selects it in the picker", prematureIntent)

            composeRule.onNodeWithTag("upi_app_picker_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("upi_picker_copied_banner").assertTextContains("Copied +919876543210", substring = true)

            // User selects Google Pay -> launches normally via ACTION_MAIN without upi://pay
            composeRule.onNodeWithTag("upi_picker_app_${PaymentLaunchHelper.GOOGLE_PAY_INDIA_PACKAGE}")
                .assertIsDisplayed()
                .performClick()
            composeRule.waitForIdle()

            val startedIntent = (hostContext as? Activity)?.let { shadowOf(it).nextStartedActivity }
                ?: shadowOf(app).nextStartedActivity
            assertNotNull("Expected Google Pay normal launch after selecting it in picker", startedIntent)
            assertEquals(PaymentLaunchHelper.GOOGLE_PAY_INDIA_PACKAGE, targetPackageOf(startedIntent!!))
            assertEquals(Intent.ACTION_MAIN, startedIntent.action)
            assertTrue(startedIntent.categories?.contains(Intent.CATEGORY_LAUNCHER) == true)
            assertNull("Selected UPI app must be opened normally without upi://pay URI", startedIntent.data)

            val toastText = ShadowToast.getTextOfLatestToast()
            assertNotNull("Expected positive launch Toast feedback", toastText)
            assertTrue("Expected copied number in feedback, got: $toastText", toastText!!.contains("+919876543210"))
            assertTrue("Expected Google Pay launch feedback, got: $toastText", toastText.contains("Opening Google Pay"))
            assertFalse(
                "Must NOT report 'no UPI app installed' when Google Pay is installed, got: $toastText",
                toastText.contains("no UPI app installed", ignoreCase = true),
            )
        } finally {
            CallManager.clearLastCompletedCall()
            ShadowToast.reset()
        }
    }
}
