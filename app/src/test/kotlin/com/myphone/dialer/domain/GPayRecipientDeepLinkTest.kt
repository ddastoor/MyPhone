package com.myphone.dialer.domain

import android.Manifest
import android.app.Activity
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
import android.net.Uri
import android.os.Build
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.content.IntentCompat
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.data.ContactPhone
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.telecom.PaymentLaunchHelper
import com.myphone.dialer.telecom.CallManager
import com.myphone.dialer.telecom.CompletedCallFollowUp
import com.myphone.dialer.ui.MainPhoneScreen
import com.myphone.dialer.ui.MainViewModel
import com.myphone.dialer.ui.components.DirectChatChooserDialog
import com.myphone.dialer.ui.tabs.ContactDetailSheet
import com.myphone.dialer.ui.theme.MyPhoneTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
class GPayRecipientDeepLinkTest {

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

    private fun Element.androidAttr(localName: String): String {
        val ns = getAttributeNS("http://schemas.android.com/apk/res/android", localName)
        return ns.ifBlank { getAttribute("android:$localName") }
    }

    private fun targetPackageOf(intent: Intent): String? =
        intent.`package`?.takeIf { it.isNotBlank() } ?: intent.component?.packageName

    private fun recordingContext(
        base: Context,
        launched: MutableList<Intent>,
    ): Context = object : ContextWrapper(base) {
        override fun startActivity(intent: Intent) {
            launched += intent
        }
    }

    private fun registerLauncherActivity(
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

    private fun registerSchemeDeepLinkActivity(
        context: Context,
        packageName: String,
        scheme: String,
        host: String,
        pathPrefix: String? = null,
        activityName: String = "$packageName.UpiPayActivity",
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
        shadowPm.addIntentFilterForActivity(
            component,
            IntentFilter(Intent.ACTION_VIEW).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                addCategory(Intent.CATEGORY_BROWSABLE)
                addDataScheme(scheme)
                addDataAuthority(host, null)
                if (!pathPrefix.isNullOrBlank()) {
                    addDataPath(pathPrefix, android.os.PatternMatcher.PATTERN_PREFIX)
                }
            },
        )

        val resolveInfo = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                this.packageName = packageName
                this.name = activityName
                this.enabled = true
                this.exported = true
                this.applicationInfo = appInfo
                if (appLabel != null) {
                    this.nonLocalizedLabel = appLabel
                }
            }
            if (appLabel != null) {
                this.nonLocalizedLabel = appLabel
            }
        }
        val bareIntent = if (scheme == "tez") PaymentLaunchHelper.buildTezIntent() else PaymentLaunchHelper.buildUpiIntent()
        shadowPm.addResolveInfoForIntent(bareIntent, resolveInfo)
    }

    private fun registerGPayWithLauncherAndUpiFilter(
        context: Context,
        appLabel: String = "Google Pay",
    ) {
        registerLauncherActivity(
            context = context,
            packageName = PaymentLaunchHelper.GOOGLE_PAY_INDIA_PACKAGE,
            appLabel = appLabel,
        )
        registerSchemeDeepLinkActivity(
            context = context,
            packageName = PaymentLaunchHelper.GOOGLE_PAY_INDIA_PACKAGE,
            scheme = "upi",
            host = "pay",
            activityName = "${PaymentLaunchHelper.GOOGLE_PAY_INDIA_PACKAGE}.UpiBridgeActivity",
            appLabel = appLabel,
        )
    }

    @Test
    fun `buildUpiPayUri and resolvePayeeAddress build mapper npci and explicit VPA URIs while ignoring emails`() {
        assertEquals(
            "9876543210@mapper.npci",
            PaymentLaunchHelper.resolvePayeeAddress("+91 98765-43210", "IN", null),
        )
        assertEquals(
            "9876543210@mapper.npci",
            PaymentLaunchHelper.resolvePayeeAddress(
                rawNumber = "+91 98765-43210",
                defaultCountryIso = "IN",
                noteOrVpaHint = "Email rahul@gmail.com | work rahul@company.co.in",
            ),
        )
        assertEquals(
            "rahul@okicici",
            PaymentLaunchHelper.resolvePayeeAddress(
                rawNumber = "+91 98765-43210",
                defaultCountryIso = "IN",
                noteOrVpaHint = "Email rahul@gmail.com, UPI: rahul@okicici.",
            ),
        )

        assertNull(PaymentLaunchHelper.extractUpiVpa("rahul@gmail.com"))
        assertNull(PaymentLaunchHelper.extractUpiVpa("rahul@yahoo.com"))
        assertNull(PaymentLaunchHelper.extractUpiVpa("rahul@outlook.com"))
        assertNull(PaymentLaunchHelper.extractUpiVpa("rahul@mapper.npci.com"))
        assertEquals("rahul@okicici", PaymentLaunchHelper.extractUpiVpa("Pay rahul@okicici!"))
        assertEquals("9876543210@mapper.npci", PaymentLaunchHelper.extractUpiVpa("VPA 9876543210@mapper.npci"))

        val mapperAddress = PaymentLaunchHelper.resolvePayeeAddress("+91 98765-43210", "IN")
        val mapperUri = PaymentLaunchHelper.buildUpiPayUri(
            payeeAddress = mapperAddress,
            payeeName = "Rahul Sharma",
            currencyCode = "INR",
        )
        assertEquals("upi", mapperUri.scheme)
        assertEquals("pay", mapperUri.host)
        assertEquals("9876543210@mapper.npci", mapperUri.getQueryParameter("pa"))
        assertEquals("Rahul Sharma", mapperUri.getQueryParameter("pn"))
        assertEquals("INR", mapperUri.getQueryParameter("cu"))
        assertTrue(mapperUri.encodedQuery?.contains("pn=Rahul%20Sharma") == true)
        assertEquals(
            "upi://pay?pa=9876543210@mapper.npci&pn=Rahul Sharma&cu=INR",
            Uri.decode(mapperUri.toString()),
        )

        val vpaUri = PaymentLaunchHelper.buildUpiPayUri(
            payeeAddress = PaymentLaunchHelper.resolvePayeeAddress(
                "+91 98765-43210",
                "IN",
                "Email rahul@gmail.com\nUPI rahul@okicici",
            ),
            payeeName = "Rahul Sharma",
        )
        assertEquals("rahul@okicici", vpaUri.getQueryParameter("pa"))
        assertEquals("Rahul Sharma", vpaUri.getQueryParameter("pn"))
        assertEquals("INR", vpaUri.getQueryParameter("cu"))

        val unnamedUri = PaymentLaunchHelper.buildUpiPayUri("9876543210@mapper.npci", "   ")
        assertFalse("pn" in unnamedUri.queryParameterNames)
        assertEquals("INR", unnamedUri.getQueryParameter("cu"))

        val tezUri = PaymentLaunchHelper.buildTezPayUri("rahul@okicici", "Rahul Sharma")
        assertEquals("tez", tezUri.scheme)
        assertEquals("upi", tezUri.host)
        assertEquals("/pay", tezUri.path)
        assertEquals("rahul@okicici", tezUri.getQueryParameter("pa"))
        assertEquals("Rahul Sharma", tezUri.getQueryParameter("pn"))
        assertEquals("INR", tezUri.getQueryParameter("cu"))
    }

    @Test
    fun `Google Pay India with both MAIN LAUNCHER and ACTION_VIEW upi pay launches ACTION_VIEW recipient screen instead of ACTION_MAIN`() {
        val baseContext = ApplicationProvider.getApplicationContext<Context>()
        val clipboard = baseContext.getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newPlainText("clear", ""))

        registerGPayWithLauncherAndUpiFilter(baseContext)

        val launched = mutableListOf<Intent>()
        val feedback = mutableListOf<String>()
        val recCtx = recordingContext(baseContext, launched)

        val ok = PaymentLaunchHelper.launchPayNumber(
            context = recCtx,
            rawNumber = "+91 98765-43210",
            defaultCountryIso = "IN",
            payeeName = "Rahul Sharma",
            noteOrVpaHint = "Email rahul@gmail.com",
        ) { feedback += it }

        assertTrue(ok)
        assertEquals("9876543210", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
        assertEquals(1, launched.size)
        val intent = launched.single()
        assertNotEquals("Must NOT fall back to ACTION_MAIN when upi://pay is registered", Intent.ACTION_MAIN, intent.action)
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals(PaymentLaunchHelper.GOOGLE_PAY_INDIA_PACKAGE, targetPackageOf(intent))
        assertTrue((intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
        assertEquals("upi", intent.data?.scheme)
        assertEquals("pay", intent.data?.host)
        assertEquals("9876543210@mapper.npci", intent.data?.getQueryParameter("pa"))
        assertEquals("Rahul Sharma", intent.data?.getQueryParameter("pn"))
        assertEquals("INR", intent.data?.getQueryParameter("cu"))
        assertEquals("Copied 9876543210 \u2022 Opening Google Pay", feedback.single())
    }

    @Test
    fun `Google Pay India uses explicit VPA when present and tez deep-link when only tez scheme is registered`() {
        val baseContext = ApplicationProvider.getApplicationContext<Context>()
        val clipboard = baseContext.getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newPlainText("clear", ""))

        registerLauncherActivity(
            context = baseContext,
            packageName = PaymentLaunchHelper.GOOGLE_PAY_INDIA_PACKAGE,
            appLabel = "Google Pay",
        )
        registerSchemeDeepLinkActivity(
            context = baseContext,
            packageName = PaymentLaunchHelper.GOOGLE_PAY_INDIA_PACKAGE,
            scheme = "tez",
            host = "upi",
            pathPrefix = "/pay",
            activityName = "${PaymentLaunchHelper.GOOGLE_PAY_INDIA_PACKAGE}.TezPayActivity",
            appLabel = "Google Pay",
        )

        val launched = mutableListOf<Intent>()
        val recCtx = recordingContext(baseContext, launched)

        val ok = PaymentLaunchHelper.launchPayNumber(
            context = recCtx,
            rawNumber = "+91 98765-43210",
            defaultCountryIso = "IN",
            payeeName = "Rahul Sharma",
            noteOrVpaHint = "Email rahul@gmail.com | Pay rahul@okicici",
        ) {}

        assertTrue(ok)
        assertEquals(1, launched.size)
        val intent = launched.single()
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals(PaymentLaunchHelper.GOOGLE_PAY_INDIA_PACKAGE, targetPackageOf(intent))
        assertEquals("tez", intent.data?.scheme)
        assertEquals("upi", intent.data?.host)
        assertEquals("/pay", intent.data?.path)
        assertEquals("rahul@okicici", intent.data?.getQueryParameter("pa"))
        assertEquals("Rahul Sharma", intent.data?.getQueryParameter("pn"))
        assertEquals("INR", intent.data?.getQueryParameter("cu"))
    }

    @Test
    fun `Multi UPI app chooser carries ACTION_VIEW recipient upi URI on both EXTRA_INTENT and EXTRA_INITIAL_INTENTS`() {
        val baseContext = ApplicationProvider.getApplicationContext<Context>()
        val clipboard = baseContext.getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newPlainText("clear", ""))

        registerGPayWithLauncherAndUpiFilter(baseContext, appLabel = "Google Pay")
        registerLauncherActivity(
            context = baseContext,
            packageName = PaymentLaunchHelper.PHONEPE_PACKAGE,
            appLabel = "PhonePe",
        )
        registerSchemeDeepLinkActivity(
            context = baseContext,
            packageName = PaymentLaunchHelper.PHONEPE_PACKAGE,
            scheme = "upi",
            host = "pay",
            activityName = "${PaymentLaunchHelper.PHONEPE_PACKAGE}.UpiBridgeActivity",
            appLabel = "PhonePe",
        )

        val launched = mutableListOf<Intent>()
        val feedback = mutableListOf<String>()
        val recCtx = recordingContext(baseContext, launched)

        val ok = PaymentLaunchHelper.launchPayNumber(
            context = recCtx,
            rawNumber = "+91 98765-43210",
            defaultCountryIso = "IN",
            payeeName = "Rahul Sharma",
        ) { feedback += it }

        assertTrue(ok)
        assertEquals("9876543210", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
        assertEquals(1, launched.size)

        val chooser = launched.single()
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        assertTrue((chooser.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)

        val primaryIntent = IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java)
        assertNotNull("Chooser must carry EXTRA_INTENT", primaryIntent)
        val initialIntents = IntentCompat.getParcelableArrayExtra(
            chooser,
            Intent.EXTRA_INITIAL_INTENTS,
            Intent::class.java,
        )?.filterIsInstance<Intent>().orEmpty()
        assertTrue("Chooser must carry PhonePe in EXTRA_INITIAL_INTENTS", initialIntents.isNotEmpty())

        val allIntents = listOf(primaryIntent!!) + initialIntents
        val allPackages = allIntents.mapNotNull(::targetPackageOf).toSet()
        assertTrue(PaymentLaunchHelper.GOOGLE_PAY_INDIA_PACKAGE in allPackages)
        assertTrue(PaymentLaunchHelper.PHONEPE_PACKAGE in allPackages)

        allIntents.forEach { targetIntent ->
            assertEquals(
                "Every chooser entry must use ACTION_VIEW instead of ACTION_MAIN",
                Intent.ACTION_VIEW,
                targetIntent.action,
            )
            assertEquals("upi", targetIntent.data?.scheme)
            assertEquals("pay", targetIntent.data?.host)
            assertEquals("9876543210@mapper.npci", targetIntent.data?.getQueryParameter("pa"))
            assertEquals("Rahul Sharma", targetIntent.data?.getQueryParameter("pn"))
            assertEquals("INR", targetIntent.data?.getQueryParameter("cu"))
        }
        assertEquals("Copied 9876543210 \u2014 choose a payment app", feedback.single())
    }

    @Test
    fun `Non-UPI Google Wallet with MAIN LAUNCHER only falls back cleanly to launcher and copies digits`() {
        val baseContext = ApplicationProvider.getApplicationContext<Context>()
        val clipboard = baseContext.getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newPlainText("clear", ""))

        registerLauncherActivity(
            context = baseContext,
            packageName = PaymentLaunchHelper.GOOGLE_PAY_GLOBAL_PACKAGE,
            appLabel = "Google Wallet",
        )

        val launched = mutableListOf<Intent>()
        val feedback = mutableListOf<String>()
        val recCtx = recordingContext(baseContext, launched)

        val ok = PaymentLaunchHelper.launchPayNumber(
            context = recCtx,
            rawNumber = "+1 (415) 555-0199",
            defaultCountryIso = "US",
            payeeName = "Rahul Sharma",
        ) { feedback += it }

        assertTrue(ok)
        assertEquals("4155550199", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
        assertEquals(1, launched.size)
        val intent = launched.single()
        assertEquals(Intent.ACTION_MAIN, intent.action)
        assertTrue(intent.categories?.contains(Intent.CATEGORY_LAUNCHER) == true)
        assertEquals(PaymentLaunchHelper.GOOGLE_PAY_GLOBAL_PACKAGE, targetPackageOf(intent))
        assertEquals("Copied 4155550199 \u2022 Opening Google Pay", feedback.single())
    }

    @Test
    fun `MainPhoneScreen post_call_followup_card Pay button dispatches ACTION_VIEW recipient deep-link with caller name and VPA`() {
        val app = ApplicationProvider.getApplicationContext<MyPhoneApplication>()
        val clipboard = app.getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newPlainText("clear", ""))

        registerGPayWithLauncherAndUpiFilter(app)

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
                displayName = "Rahul Sharma",
                direction = CallDirectionType.INCOMING,
                durationSeconds = 90L,
                endedAtMillis = System.currentTimeMillis(),
                latestNote = "Email rahul@gmail.com\nUPI: rahul@okicici",
                contactEmail = "rahul@gmail.com",
            )
            composeRule.waitForIdle()

            while (shadowOf(app).nextStartedActivity != null) {
                // drain unrelated startup intents
            }
            (hostContext as? Activity)?.let { act ->
                while (shadowOf(act).nextStartedActivity != null) {
                    // drain unrelated host activity intents
                }
            }
            ShadowToast.reset()

            composeRule.onNodeWithTag("post_call_followup_card").assertIsDisplayed()
            composeRule.onNodeWithTag("action_pay_number").performScrollTo().assertIsDisplayed().performClick()
            composeRule.waitForIdle()

            assertEquals("9876543210", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
            val startedIntent = (hostContext as? Activity)?.let { shadowOf(it).nextStartedActivity }
                ?: shadowOf(app).nextStartedActivity
            assertNotNull("Expected Google Pay ACTION_VIEW intent from post_call_followup_card", startedIntent)
            assertEquals(Intent.ACTION_VIEW, startedIntent!!.action)
            assertEquals(PaymentLaunchHelper.GOOGLE_PAY_INDIA_PACKAGE, targetPackageOf(startedIntent))
            assertEquals("upi", startedIntent.data?.scheme)
            assertEquals("pay", startedIntent.data?.host)
            assertEquals("rahul@okicici", startedIntent.data?.getQueryParameter("pa"))
            assertEquals("Rahul Sharma", startedIntent.data?.getQueryParameter("pn"))
            assertEquals("INR", startedIntent.data?.getQueryParameter("cu"))
        } finally {
            CallManager.clearLastCompletedCall()
            ShadowToast.reset()
        }
    }

    @Test
    fun `DirectChatChooserDialog Pay Number dispatches ACTION_VIEW recipient deep-link with mapper npci fallback`() {
        val app = ApplicationProvider.getApplicationContext<MyPhoneApplication>()
        val clipboard = app.getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newPlainText("clear", ""))

        registerGPayWithLauncherAndUpiFilter(app)

        var hostContext: Context? = null
        try {
            composeRule.setContent {
                hostContext = LocalContext.current
                MyPhoneTheme(dynamicColor = false) {
                    DirectChatChooserDialog(
                        rawNumber = "+91 98765-43210",
                        defaultCountryIso = "IN",
                        onDismiss = {},
                        onSelectPlatform = { _, _ -> },
                        payeeName = "Rahul Sharma",
                        noteOrVpaHint = "Email rahul@gmail.com",
                    )
                }
            }

            while (shadowOf(app).nextStartedActivity != null) {
                // drain unrelated intents
            }
            (hostContext as? Activity)?.let { act ->
                while (shadowOf(act).nextStartedActivity != null) {
                    // drain unrelated intents
                }
            }
            ShadowToast.reset()

            composeRule.onNodeWithTag("action_pay_number").assertIsDisplayed().performClick()
            composeRule.waitForIdle()

            assertEquals("9876543210", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
            val startedIntent = (hostContext as? Activity)?.let { shadowOf(it).nextStartedActivity }
                ?: shadowOf(app).nextStartedActivity
            assertNotNull("Expected Google Pay ACTION_VIEW intent from DirectChatChooserDialog", startedIntent)
            assertEquals(Intent.ACTION_VIEW, startedIntent!!.action)
            assertEquals(PaymentLaunchHelper.GOOGLE_PAY_INDIA_PACKAGE, targetPackageOf(startedIntent))
            assertEquals("upi", startedIntent.data?.scheme)
            assertEquals("pay", startedIntent.data?.host)
            assertEquals("9876543210@mapper.npci", startedIntent.data?.getQueryParameter("pa"))
            assertEquals("Rahul Sharma", startedIntent.data?.getQueryParameter("pn"))
            assertEquals("INR", startedIntent.data?.getQueryParameter("cu"))
        } finally {
            ShadowToast.reset()
        }
    }

    @Test
    fun `ContactDetailSheet Pay Number dispatches ACTION_VIEW recipient deep-link with contact name and VPA note`() {
        val app = ApplicationProvider.getApplicationContext<MyPhoneApplication>()
        val clipboard = app.getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newPlainText("clear", ""))

        registerGPayWithLauncherAndUpiFilter(app)

        val contact = PhoneContact(
            id = 42L,
            displayName = "Rahul Sharma",
            phones = listOf(ContactPhone("+91 98765-43210", "Mobile")),
            email = "rahul@gmail.com",
            notes = "Preferred UPI: rahul@ybl",
        )

        var hostContext: Context? = null
        try {
            composeRule.setContent {
                hostContext = LocalContext.current
                MyPhoneTheme(dynamicColor = false) {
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
                        defaultCountryIso = "IN",
                    )
                }
            }

            while (shadowOf(app).nextStartedActivity != null) {
                // drain unrelated intents
            }
            (hostContext as? Activity)?.let { act ->
                while (shadowOf(act).nextStartedActivity != null) {
                    // drain unrelated intents
                }
            }
            ShadowToast.reset()

            composeRule.onNodeWithTag("action_pay_number").performScrollTo().assertIsDisplayed().performClick()
            composeRule.waitForIdle()

            assertEquals("9876543210", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
            val startedIntent = (hostContext as? Activity)?.let { shadowOf(it).nextStartedActivity }
                ?: shadowOf(app).nextStartedActivity
            assertNotNull("Expected Google Pay ACTION_VIEW intent from ContactDetailSheet", startedIntent)
            assertEquals(Intent.ACTION_VIEW, startedIntent!!.action)
            assertEquals(PaymentLaunchHelper.GOOGLE_PAY_INDIA_PACKAGE, targetPackageOf(startedIntent))
            assertEquals("upi", startedIntent.data?.scheme)
            assertEquals("pay", startedIntent.data?.host)
            assertEquals("rahul@ybl", startedIntent.data?.getQueryParameter("pa"))
            assertEquals("Rahul Sharma", startedIntent.data?.getQueryParameter("pn"))
            assertEquals("INR", startedIntent.data?.getQueryParameter("cu"))
        } finally {
            ShadowToast.reset()
        }
    }

    @Test
    fun `AndroidManifest declares upi pay host in queries with zero INTERNET or QUERY_ALL_PACKAGES permissions`() {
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

        val viewDataPairs = mutableSetOf<Pair<String, String>>()
        for (qIdx in 0 until queriesNodes.length) {
            val queriesEl = queriesNodes.item(qIdx) as? Element ?: continue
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
                        val dataEl = dataNodes.item(dIdx) as? Element ?: continue
                        val scheme = dataEl.androidAttr("scheme")
                        val host = dataEl.androidAttr("host")
                        if (scheme.isNotBlank()) {
                            viewDataPairs += (scheme to host)
                        }
                    }
                }
            }
        }

        assertTrue(
            "Manifest <queries> must declare ACTION_VIEW with <data android:scheme=\"upi\" android:host=\"pay\" />",
            ("upi" to "pay") in viewDataPairs,
        )
        assertTrue(
            "Manifest <queries> must declare ACTION_VIEW with <data android:scheme=\"tez\" android:host=\"upi\" />",
            ("tez" to "upi") in viewDataPairs,
        )
    }
}
